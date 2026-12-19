package com.starcabin.spatial.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.*

/** The flight deck is the chart's coordinate frame, even in a compact room. */
internal class NavigationProjector(private val hit:(Entity, Float)->Unit){
    private val parts=mutableMapOf<String,Entity>()
    private var scene:Entity?=null
    private val throttle=ChartThrottle()
    private val fingerLatch=BooleanArray(2)
    private val stops=SectorId.entries
    private val radius=floatArrayOf(.060f,.049f,.041f,.055f)
    private val anchors=mutableListOf<Vector3>()
    var zoom=1f;var twist=0f;var center=V(0f,.305f,.04f)
    private var rayReady=false
    private var pinching=false
    private var hover=-1
    private var pinAge=0f
    // Tap a far planet with a short pinch. A second hand always takes precedence.
    fun raySelect(eye:Vector3?,tip:Vector3?,strength:Float,second:Float,dt:Float){
        val map=scene
        if(map==null||eye==null||FlightChart.plan.value==null||growth<1f||second>.35f){
            rayReady=false;pinching=false;hover=-1;return
        }
        if(strength<.32f){
            if(pinching&&hover>=0&&pinAge<.6f)FlightChart.preview(stops[hover])
            pinching=false;rayReady=true;hover=-1;return
        }
        if(tip==null){pinching=false;rayReady=false;return}
        if(strength>.72f&&rayReady){
            pinching=true;rayReady=false;pinAge=0f
        }
        if(!pinching)return
        pinAge+=dt
        fun local(p:Vector3)=map.convertPositionFrom(p,null).let{V(it.x,it.y,it.z)}
        val origin=local(eye)
        val direction=local(tip)-origin
        hover=-1
        if(direction.length()<.13f)return
        val axis=direction*(1f/direction.length())
        var best=1f
        for(i in anchors.indices){
            val c=anchors[i]
            val path=V(c.x,c.y,c.z)-origin
            val depth=path.x*axis.x+path.y*axis.y+path.z*axis.z
            if(depth<direction.length()+radius[i])continue
            val error=(path-axis*depth).length()/(radius[i]+.008f)
            if(error<best){hover=i;best=error}
        }
    }
    private var growth=0f
    fun bind(root:Entity){
        scene=root
        fun walk(n:Entity){
            parts[n.getName()]=n
            n.getChildren().forEach(::walk)
        }
        walk(root)
        for(i in stops.indices){
            val e=parts["ChartStop"+i]
            if(e==null){root.enabled=false;scene=null;Log.w("CabinPanel","Missing chart stop $i");return}
            anchors.add(root.convertPositionFrom(Vector3(0f,0f,0f),e))
            e.setName("Interact_ChartStop"+i)
            hit(e,radius[i])
        }
        root.rotEuler(-12.38f,0f,0f)
        root.enabled=false
        Log.i("CabinPanel","NAV_ATLAS "+anchors.joinToString()+" legs="+parts.keys.count{it.startsWith("Leg")})
    }
    private fun touch(side:Int,world:Vector3?,allowOpen:Boolean,orrery:Entity?,st:CabinState) {
        if(world==null){fingerLatch[side]=false;return}
        val sheet=scene?:return
        if(FlightChart.plan.value==null){
            val local=orrery?.convertPositionFrom(world,null)?:return
            val d=local.x*local.x+(local.y-.177f)*(local.y-.177f)+local.z*local.z
            if(allowOpen && d<.005f && !fingerLatch[side]){
                fingerLatch[side]=true;FlightChart.show(st)
            }else if(d>.012f)fingerLatch[side]=false
            return
        }
        if(growth<1f)return
        val tip=sheet.convertPositionFrom(world,null)
        var near=false
        for(i in anchors.indices){
            val c=anchors[i]
            val dx=c.x-tip.x;val dy=c.y-tip.y;val dz=c.z-tip.z
            val dist=dx*dx+dy*dy+dz*dz
            if(dist<(radius[i]+.025f)*(radius[i]+.025f))near=true
            if(!fingerLatch[side] && dist<radius[i]*radius[i]){
                fingerLatch[side]=true;FlightChart.preview(stops[i])
                break
            }
        }
        if(!near)fingerLatch[side]=false
    }
    fun frame(dt:Float,st:CabinState,orrery:Entity?,left:Vector3?,right:Vector3?,canTouch:Boolean,depart:(SectorId)->Unit) {
        val sheet=scene?:return
        val p=FlightChart.plan.value
        if(!st.canPlot() || p!=null && p.source!=st.sector){
            if(p!=null)FlightChart.close()
            sheet.enabled=false;growth=0f;fingerLatch.fill(false)
            throttle.crossing(null,st.throttle)
            return
        }
        if(canTouch){ touch(0,left,true,orrery,st);touch(1,right,true,orrery,st) }
        val plan=FlightChart.plan.value
        if(throttle.crossing(plan,st.throttle)){
            FlightChart.take(st)?.let(depart)
            sheet.enabled=false;growth=0f
            return
        }
        sheet.enabled=plan!=null
        if(plan==null){growth=0f;return}
        growth=(growth+dt*3.2f).coerceAtMost(1f)
        val u=growth*growth*(3f-2f*growth)
        sheet.place(Vector3(center.x*u,.11f+(center.y-.11f)*u,-.225f+(center.z+.225f)*u))
        sheet.scaleTo((.01f+.99f*u)*zoom)
        sheet.rotEuler(-12.38f,twist,0f)
        val target=(plan.target?:st.fix.goal).ordinal
        val p0=st.fix.at.plot()
        val start=Vector3(p0.x.toFloat(),p0.y.toFloat(),.054f)
        val end=anchors[target]
        val dx=end.x-start.x;val dy=end.y-start.y
        val length=kotlin.math.hypot(dx,dy)
        parts["Leg"]?.apply{
            enabled=length>.001f
            if(length>.001f){
                place(start)
                scaleVec(length*10f,1f,1f)
                rotEuler(0f,0f,Math.toDegrees(kotlin.math.atan2(dy,dx).toDouble()).toFloat())
            }
        }
        parts["Pilot"]?.place(Vector3(start.x,start.y,.078f))
        parts["Here"]?.apply{place(Vector3(start.x,start.y,.072f));scaleTo(.39f)}
        parts["Fix"]?.apply{enabled=st.fix.range(stops[target])>1.0;place(end);scaleTo(.87f)}
    }
    fun close(){parts.clear();anchors.clear();scene=null;FlightChart.close()}
}
