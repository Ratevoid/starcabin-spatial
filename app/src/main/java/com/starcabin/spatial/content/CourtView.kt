package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.DreamGarden
import com.starcabin.spatial.model.V
import kotlin.math.*

internal class CourtView(val model:Entity,val memory:Entity){
    private val parts=HashMap<String,Entity>()
    private fun collect(e:Entity){
        val name=e.getName()
        if(name.startsWith("RC_"))parts[name.substring(3)]=e
        for(child in e.getChildren())collect(child)
    }
    private fun part(name:String)=requireNotNull(parts[name]){"Court GLB missing $name"}
    private fun nodes(name:String,n:Int)=Array(n){part(name+it)}
    init {collect(model);collect(memory)}
    private val moth=nodes("Moth",20)
    private val left=nodes("Left",20)
    private val right=nodes("Right",20)
    private val last=arrayOfNulls<V>(19)
    private val heading=FloatArray(19)
    private val doors=nodes("Door",2)
    private val steps=nodes("Step",13)
    private val shutters=nodes("Shutter",18)
    private val beds=nodes("Bed",8)
    private val stems=nodes("Stem",2)
    private val seeds=nodes("Seed",2)
    private val plants=nodes("Plant",2)
    private val orbit=nodes("Orbit",3)
    private val atlas=part("Atlas")
    private val chart=part("Chart")
    private fun V.pos()=Vector3(x,y,z)
    private fun ease(x:Float)=x.coerceIn(0f,1f).let{it*it*(3-2*it)}
    private val degrees=180f/PI.toFloat()
    private var prevBridge=-1f
    private var prevDoor=-1f
    private var prevSun=-1f
    fun souvenir(c:DreamGarden,t:Float,lit:Boolean){
        memory.enabled=lit&&(c.remembered||c.archive||c.seeds.any{it})
        if(!memory.selfEnabled)return
        moth[19].enabled=c.remembered
        if(c.remembered){
            moth[19].place(c.souvenir(t).pos())
            moth[19].scaleTo(.27f)
            moth[19].rotEuler(18f,t*25f,0f)
            beat(19,34f+sin(t*16)*29f)
        }
        chart.enabled=c.archive
        chart.rotEuler(0f,t*22f,0f)
        for(i in 0..1)plants[i].enabled=c.seeds[i]
    }
    private fun beat(i:Int,a:Float){
        left[i].rotEuler(0f,0f,-a)
        right[i].rotEuler(0f,0f,a)
    }
    private fun swarm(c:DreamGarden,t:Float){
        for(i in 0..18){
            val p=c.dancer(i)
            val body=moth[i]
            body.place(p.pos())
            val old=last[i]
            last[i]=p
            if(i==18){
                body.scaleTo(28f+9f*c.sun)
                body.rotEuler(68f-46f*c.sun,0f,4f*sin(t))
                val slow=5f*sin(t*2f)
                val flight=38f+36f*sin(t*3.6f)
                val blend=ease(c.sun*2f)
                fun wing(k:Int)=(73f-70f*c.wings[k]+slow)*(1-blend)+flight*blend
                left[i].rotEuler(0f,0f,-wing(0))
                right[i].rotEuler(0f,0f,wing(1))
                continue
            }
            if(i==17&&c.door==0f){
                body.scaleTo(2.15f)
                body.rotEuler(88f,90f,0f)
                beat(i,20f+14f*sin(3f*t))
                continue
            }
            val rest=i==0&&c.resting
            if(old!=null&&!rest){
                val v=p-old
                if(hypot(v.x,v.z)>.0004f){
                    val delta=atan2(-v.x,-v.z)-heading[i]
                    heading[i]+=atan2(sin(delta),cos(delta))*.17f
                }
            }
            val f=t*(15f+i%5*1.37f)+i*2.37f
            body.rotEuler(if(rest)8f else 19f+7f*sin(f*.45f),heading[i]*degrees,if(rest)0f else 12f*cos(f*.35f))
            body.scaleTo(if(i==0).77f else if(i==17)1.2f else .36f+.052f*(i%4))
            beat(i,if(rest)30f+21f*sin(t*3.1f) else 33f+45f*sin(f))
        }
    }
    fun draw(c:DreamGarden,t:Float){
        swarm(c,t)
        for(i in 0..1){
            val growth=ease(c.growth[i])
            beds[i].scaleVec(.48f,.085f+.48f*growth,.48f)
            stems[i].scaleVec(1f,.05f+.95f*growth,1f)
            seeds[i].enabled=!c.seeds[i]
        }
        if(prevDoor!=c.door){
            prevDoor=c.door
            for(i in 0..1)doors[i].place(Vector3(-15.99f,0f,(if(i==0)1.43f else -1.43f)*ease(c.door)))
        }
        if(c.door>0f){
            for(i in 0..2)orbit[i].rotEuler(21f+i*44f,t*(10f+6f*i),t*(25f-18f*i))
            atlas.rotEuler(0f,t*22f,0f)
        }
        if(prevBridge!=c.bridge){
            prevBridge=c.bridge
            for(i in steps.indices){
                val f=ease((c.bridge*16-i)/4)
                steps[i].place(Vector3(0f,-3.3f*(1-f),-17.5f-i))
                steps[i].rotEuler((1-f)*68.18f,0f,0f)
            }
        }
        if(prevSun!=c.sun){
            prevSun=c.sun
            val f=ease(c.sun)
            for(e in shutters)e.place(Vector3(5.91f*f,0f,0f))
            for(i in 2..7)beds[i].scaleVec(1f,.15f+.85f*f,1f)
        }
    }
}
