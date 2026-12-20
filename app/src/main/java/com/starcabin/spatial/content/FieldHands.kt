package com.starcabin.spatial.content

import android.content.Context
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import org.json.JSONArray
import kotlin.math.sin

/** Preview uses the same joint frames as hands.js. On a headset keep tracked hands. */
internal class FieldHands(ctx:Context){
    private val frames=JSONArray(ctx.assets.open("v87/hands.json").bufferedReader().use{it.readText()})
    private fun JSONArray.f(n:Int)=getDouble(n).toFloat()
    private fun JSONArray.q(n:Int=0)=Quat(f(n),f(n+1),f(n+2),f(n+3))
    private val rigs=arrayOfNulls<FlightWear>(2)
    private val poses=Array(2){i->Array(3){j->
        val pose=frames.getJSONArray(i).getJSONObject(j)
        val bones=pose.getJSONArray("bones")
        val bind=(0 until bones.length()).associate{
            val a=bones.getJSONArray(it)
            a.getInt(0) to Transform(Vector3(a.f(1),a.f(2),a.f(3)),a.q(4),Vector3(1f,1f,1f))
        }
        Triple(pose.getJSONArray("p"),pose.getJSONArray("q").q(),bind)
    }}
    fun bind(i:Int,entity:Entity){rigs[i]=FlightWear(entity,i)}
    fun draw(t:Float,pose:Int,held:Boolean=false){
        for(i in 0..1){
            val rig=rigs[i]?:continue
            if(pose<0){rig.display(false);continue}
            val (p,q,bind)=poses[i][pose]
            val h=.0035f*sin(t*1.45f+(if(i==0)-.36f else .36f))
            val wrist=when(pose){
                0->Vector3(p.f(0),p.f(1)+h-.43f,p.f(2)-.76f)
                1->Vector3(p.f(0),p.f(1)+h+(if(i==1&&held).10f else 0f),p.f(2)-.05f)
                else->Vector3(p.f(0),p.f(1)+h-.05f,p.f(2)-.68f)
            }
            rig.demo(wrist,q,bind,1f)
        }
    }
}
