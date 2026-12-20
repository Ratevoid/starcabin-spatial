package com.starcabin.spatial.content

import android.content.Context
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.*
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

/** World-space watch, independent of the cabin's recenter and orbital transforms. */
internal class MeridianWatch {
    val root=Entity().apply{setName("WristMeridian");components.set(TransformComponent());enabled=false}
    private var lid:Entity?=null
    private var latch:Entity?=null
    var menuPress=false
    var floating=false
        private set
    fun bindLatch(bind:(Entity)->Unit){latch?.let(bind)}
    val action=WristCatch()
    private var aimed:Float?=null
    private var previousRoom:GateRoom?=null
    private var pendingHeading:Float?=null
    private var mountingLogged=false
    val seeking get()=pendingHeading!=null
    private fun findSpace(eye:V,room:GateRoom?,gate:GateGesture){
        val heading=pendingHeading?:return
        if(room==null||gate.active||gate.fixed!=null)return
        previousRoom=room
        val candidate=room.opening(eye,heading)?:return
        if(gate.deploy(candidate,room))pendingHeading=null
    }
    private var preview:Demo?=null
    var demoTime=0f
        private set
    val playing get()=preview!=null && demoTime<6.15f
    var closeToCatch=false
        private set
    var aiming=false
        private set
    private fun Vector3.v()=V(x,y,z)
    private fun V.xyz()=Vector3(x,y,z)
    private fun Quat.inv()=Quat(-x,-y,-z,w)
    private fun Quat.rotate(p:V)=rotateVector(p.xyz()).v()
    private fun Quat.product(q:Quat)=Quat(w*q.x+x*q.w+y*q.z-z*q.y,w*q.y-x*q.z+y*q.w+z*q.x,
        w*q.z+x*q.y-y*q.x+z*q.w,w*q.w-x*q.x-y*q.y-z*q.z)

    fun attach(model:Entity,context:Context,demo:Boolean){
        fun visit(e:Entity){
            when(e.getName()){
                "MeridianLid" -> lid=e
                "MeridianLatch" -> latch=e
            }
            e.getChildren().forEach(::visit)
        }
        visit(model)
        if(lid==null||latch==null)android.util.Log.e("StarCabinWatch","MISSING articulated nodes")
        if(demo)preview=Demo(context)
    }
    private class Demo(ctx:Context){
        private val poses=JSONObject(ctx.assets.open("meridian-demo.json").bufferedReader().use{it.readText()})
        private fun JSONArray.v(i:Int)=getDouble(i).toFloat()
        private fun JSONArray.q(i:Int=0)=Quat(v(i),v(i+1),v(i+2),v(i+3))
        private fun skeleton(id:String):Map<Int,Transform>{
            val a=poses.getJSONArray(id)
            return (0 until a.length()).associate {
                val j=a.getJSONArray(it)
                j.getInt(0) to Transform(Vector3(j.v(1),j.v(2),j.v(3)),j.q(4),Vector3(1f,1f,1f))
            }
        }
        val l=skeleton("left");val r=skeleton("right")
        val lq=poses.getJSONArray("leftQ").q()
        val rq=poses.getJSONArray("rightQ").q()
        val wq=poses.getJSONArray("mountQ").q()
        val pad=poses.getJSONArray("pad").let{V(it.v(0),it.v(1),it.v(2))}
    }
    fun hide(){
        floating=false;root.enabled=false;closeToCatch=false;aiming=false;aimed=null;action.lost()
    }
    fun tick(dt:Float,stamp:Long,eye:V,head:Quat,points:List<List<Vector3?>>,fresh:Boolean,
             room:GateRoom?,gate:GateGesture,gloves:Array<FlightWear?>,stageYaw:Float,
             stagePoint:(Vector3)->Vector3,allowFloating:Boolean=false,onClick:()->Unit){
        action.advance(if(playing)min(dt,.045f) else dt)
        if(pendingHeading!=null && room!==previousRoom)findSpace(eye,room,gate)
        if(!action.unfolded&&!gate.active&&(gate.fixed!=null||gate.waitingForScan))gate.closeDoor()
        if(latch==null||lid==null){hide();return}
        val position:V
        val orientation:Quat
        val scale:Float
        val finger:V?
        val sampleId:Long
        floating=false
        val demo=preview
        val forward=head.rotate(V(0f,0f,-1f))
        val yaw=atan2(-forward.x,-forward.z)
        if(demo!=null && playing){
            // In an emulator with no hands, replay local joint poses through the same contact test.
            // Clamp time to avoid skipping the four-millimetre button travel during shader compilation.
            if(room!=null)demoTime+=dt.coerceIn(0f,.045f)
            val t=demoTime
            fun ease(x:Float)=WristCatch.ease(x)
            val show=ease((t-.3f)/.85f)*(1-ease((t-4.28f)/.85f))
            val press=ease((t-1.55f)/.79f)*(1-ease((t-3.46f)/.65f))
            val gap=.057f*(1-ease((t-2.18f)/.68f))-.004f*ease((t-2.86f)/.27f)+.09f*ease((t-3.22f)/.45f)
            scale=1f
            orientation=head.product(demo.wq)
            position=eye+head.rotate(V(-.040f,-.055f-(1-show)*.5f,-.405f))
            val left=position-orientation.rotate(V(0f,-.066f,.053f))
            val pad=position+orientation.rotate(V(.0384f,0f,.0205f+gap))+head.rotate(V(.21f,-.18f,0f))*(1-press)
            val rq=head.product(demo.rq)
            val right=pad-rq.rotate(demo.pad)
            if(t>3f&&!mountingLogged){
                mountingLogged=true
                android.util.Log.i("StarCabinWatch","MERIDIAN_RIG eye=$eye watch=$position left=$left right=$right yaw=$yaw orientation=$orientation head=$head")
            }
            val a=-stageYaw*PI.toFloat()/360f
            val local=Quat(0f,sin(a),0f,cos(a))
            gloves[0]?.demo(stagePoint(left.xyz()),local.product(head.product(demo.lq)),demo.l,scale)
            gloves[1]?.demo(stagePoint(right.xyz()),local.product(rq),demo.r,scale)
            finger=orientation.inv().rotate(right+rq.rotate(demo.pad)-position)-V(0f,0f,.0031f)
            sampleId=(t*1000).toLong()
            if(t>=6.15f)gloves.forEach { it?.display(false) }
        }else{
            val coords=points.getOrNull(0)?.map{it?.v()}
            val pose=if(fresh&&coords!=null)PilotAnatomy.solve(true,coords) else null
            if(pose==null){
                if(!allowFloating){hide();return}
                floating=true
                orientation=head
                scale=1.75f
                position=eye+head.rotate(V(-.105f,-.016f,-.44f))
            }else{
            scale=pose.scale.coerceIn(.82f,1.17f)
            val rot=pose.rotation
            orientation=Quat(rot.x,rot.y,rot.z,rot.w).product(Quat(0f,1f,0f,0f))
            position=pose.wrist+orientation.rotate(V(0f,-.066f,.053f))*scale
            }
            val tip=points.getOrNull(1)?.getOrNull(10)?.v()
            finger=tip?.let { orientation.inv().rotate(it-position)*(1f/scale) }
            sampleId=stamp
        }
        root.enabled=true;root.place(position.xyz());root.scaleTo(scale);root.tf()?.setQuaternion(orientation)
        val view=orientation.inv().rotate(eye-position)
        aiming=view.z>.08f&&(eye-position).length()<.77f
        if(!aiming)aimed=null else if(aimed==null)aimed=yaw
        closeToCatch=aiming&&finger!=null&&(finger-V(.0384f,0f,.0174f)).length()<.072f
        val menu=menuPress
        menuPress=false
        if(action.sample(sampleId,if(aiming)finger else null)||menu&&aiming&&!action.busy){
            val heading=aimed?:yaw
            val door=gate.fixed
            val allowed=if(door!=null){
                val diff=eye-door.center
                !gate.active && abs(diff.x*sin(door.yaw)+diff.z*cos(door.yaw))>.37f
            }else true
            if(allowed){
                pendingHeading=if(action.unfolded)null else heading
                previousRoom=null
                action.toggle()
                findSpace(eye,room,gate)
                onClick()
                if(demo!=null)android.util.Log.i("StarCabinWatch","MERIDIAN_POSE "+gate.fixed)
            }
            android.util.Log.i("StarCabinWatch","MERIDIAN_PRESS depth=${action.depth} deployed=${gate.fixed!=null} allowed=$allowed")
        }
        latch?.place(Vector3(.040f,0f,.0174f-action.depth))
        lid?.rotEuler(-action.angle,0f,0f)
    }
    fun shown(p:DoorPose?):DoorPose?{
        if(p==null||action.seam<.001f)return null
        return p.copy(width=p.width*action.width,height=p.height*action.seam,
            center=p.center-V(0f,p.height*(1-action.seam)*.5f,0f))
    }
}
