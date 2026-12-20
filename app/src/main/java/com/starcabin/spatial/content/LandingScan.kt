package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.starcabin.spatial.model.*
import kotlin.math.*

// Desktop landing-scan.js uses line segments. Give them a finite width for both eyes.
internal class LandingScan(private val root:Entity){
    private val bounds=BoundingBox(center=Vector3(0f,.145f,0f),halfExtent=Vector3(.18f,.16f,.18f))
    private val light=UnlitMaterial.create(BlendingMode.ADD).apply{
        setBaseColor(Color4(1f,1f,1f,.88f))
        setCullingMode(MaterialCullingMode.NONE);setApplyToneMapping(false)
        setDepthTest(true);setDepthWrite(false)
    }
    private var mesh:MeshResource?=null
    private var image:ModelEntity?=null
    private var delay=0f
    private var last=""
    private var sampleState:List<Any>?=null
    fun close(){image?.destroy(true);mesh?.close()}
    fun frame(f:FieldTrip,enabled:Boolean,dt:Float){
        image?.enabled=enabled
        if(!enabled){delay=0f;last="";sampleState=null;return}
        delay-=dt
        if(delay>0)return
        delay=.13f
        val current=listOf(f.site,f.x,f.z,f.angle,f.altitude,f.floats,if(f.floats)f.water else 0f)
        if(current==sampleState)return
        sampleState=current
        val pad=f.pad()
        val legal=f.canLand(pad)
        val state="${f.site} $legal"
        if(last!=state){android.util.Log.i("StarCabinScene","V87_SCAN $state slope="+pad.degrees);last=state}
        val span=min(90f,14f+f.altitude*.22f)
        val scale=.129f/span
        val pos=ArrayList<Vector3>(4100);val colors=ArrayList<Color4>(4100);val indices=ArrayList<Int>(6200)
        fun line(a:Vector3,b:Vector3,ca:Color4,cb:Color4,dx:Float,dz:Float){
            val k=pos.size
            pos.add(Vector3(a.x-dx,a.y,a.z-dz));pos.add(Vector3(a.x+dx,a.y,a.z+dz))
            pos.add(Vector3(b.x+dx,b.y,b.z+dz));pos.add(Vector3(b.x-dx,b.y,b.z-dz))
            colors.add(ca);colors.add(ca);colors.add(cb);colors.add(cb)
            indices.add(k);indices.add(k+1);indices.add(k+2);indices.add(k);indices.add(k+2);indices.add(k+3)
        }
        val points=Array(529){Vector3(0f,0f,0f)}
        val tint=Array(529){Color4(0f,0f,0f,1f)}
        for(j in 0..22)for(i in 0..22){
            val k=j*23+i
            val x=(i-11)*span/11;val z=(j-11)*span/11
            val d=hypot(x,z)
            val h=f.sampleLocal(x,z)-pad.h
            val alarm=abs(h)/max(.01f,d)>.14f||(f.site!=Expedition.Port.EMBER&&d<span*.5f&&i%3==2&&j%3==2&&!f.pad(x,z).safe)
            val mask=max(.08f,1-(d/span).pow(3))
            points[k]=Vector3(x*scale,.118f+(h*scale*2).coerceIn(-.055f,.055f),z*scale)
            tint[k]=if(alarm)Color4(mask,.32f*mask,.045f*mask,1f) else Color4(.1f*mask,.92f*mask,mask,1f)
            if(i>0)line(points[k-1],points[k],tint[k-1],tint[k],0f,.00085f)
            if(j>0)line(points[k-23],points[k],tint[k-23],tint[k],.00075f,0f)
        }
        val top=Vector3(0f,.143f+.09f*min(1f,f.altitude/55),0f)
        val probe=if(legal)Color4(.56f,1f,.94f,1f) else Color4(1f,.47f,.25f,1f)
        for((x,z) in FlightPad.feet.take(6)){
            line(top,Vector3(x*scale,.118f+(f.sampleLocal(x,z)-pad.h)*scale*2,z*scale),probe,probe,.00065f,0f)
        }
        for(i in 1..4)line(Vector3(0f,top.y-.002f*i,0f),Vector3(0f,top.y+.002f*i,0f),probe,probe,.002f*(5-i),0f)
        val data=MeshModel(positions=pos,triangleIndices=indices,colors=colors)
        val old=mesh
        if(old==null){
            val m=MeshResource.createWithMeshModel(data,bounds,"LandingGrid")
            mesh=m;image=ModelEntity(m,light).also{root.addChild(it);it.setName("TerrainScan");it.enabled=true}
        }else old.replaceWithMeshModel(data,bounds)
    }
}
