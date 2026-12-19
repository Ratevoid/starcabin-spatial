package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.ReverseSnow
import com.starcabin.spatial.model.V
import kotlin.math.*

internal class FrostView(val root:Entity){
    private val parts=HashMap<String,Entity>()
    private fun collect(e:Entity){
        if(e.getName().startsWith("RF_"))parts[e.getName().drop(3)]=e
        for(child in e.getChildren())collect(child)
    }
    init {collect(root)}
    private fun nodes(prefix:String,count:Int)=Array(count){requireNotNull(parts[prefix+it]){"Missing $prefix$it"}}
    private val snow=nodes("Flake",ReverseSnow.FLAKES)
    private val petals=nodes("Petals",ReverseSnow.LIMIT)
    private val stems=nodes("Stem",ReverseSnow.LIMIT)
    private fun V.vector()=Vector3(x,y,z)
    private var showingSnow:Boolean?=null
    fun draw(c:ReverseSnow,t:Float,onFoot:Boolean=true){
        if(onFoot!=showingSnow){
            showingSnow=onFoot
            for(o in snow)o.enabled=onFoot
        }
        if(onFoot)for(i in snow.indices){
            val o=snow[i]
            val s=if(i==0)c.size else .24f+.08f*(i%4)
            val a=t*47f+i*79f
            o.place(c.flakes[i].vector())
            o.scaleTo(s)
            if(i==0&&c.held)o.rotEuler(64f,c.face,0f)
            else o.rotEuler(52f+30f*sin(a*.028f),a*.43f,a)
        }
        for(i in stems.indices){
            val f=c.flowers.getOrNull(i)
            val visible=f!=null&&!c.lifted(f)&&f.local.length()<84f
            val stem=stems[i];val flower=petals[i]
            stem.enabled=visible;flower.enabled=visible
            if(!visible)continue
            val g=f.growth.coerceAtLeast(.001f)
            val width=(.74f+f.stretch*.36f)*sqrt(g)
            stem.place(f.local.vector())
            stem.scaleVec(width,f.height*g,width)
            stem.rotEuler(0f,f.turn,0f)
            flower.place(f.heart.vector())
            val unfold=.08f+.92f*((g-.48f)/.52f).coerceIn(0f,1f)
            val r=f.width*unfold
            flower.scaleVec(r,(.86f+.28f*f.tilt-.45f*f.pulse)*sqrt(g),r)
            flower.rotEuler(f.tilt*21f+sin(i+t)*3f,f.turn+85f*f.pulse,4f*sin(t*1.3f+i))
        }
    }
}
