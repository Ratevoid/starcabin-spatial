package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3

// Keep imported per-vertex colour and falloff. Changing the existing material
// avoids flattening the three star populations into white quads.
internal fun applyStellarBlend(root: Entity): Int {
    var count = 0
    fun visit(e: Entity) {
        val slots = e.components[ModelComponent::class.java]?.materials
        if (slots != null) for (i in 0 until slots.size) {
            val mat = slots[i] as? UnlitMaterial ?: continue
            mat.setBlendingMode(BlendingMode.ADD)
            mat.setApplyToneMapping(false)
            mat.setDepthWrite(false)
            mat.setDepthTest(true)
            slots[i] = mat
            count++
        }
        e.getChildren().forEach(::visit)
    }
    visit(root)
    return count
}

internal class CabinGlints(private val texture: TextureResource) {
    private val quad = MeshResource.createWithMeshModel(
        MeshModel(positions=listOf(Vector3(-.5f,-.5f,0f),Vector3(.5f,-.5f,0f),
            Vector3(.5f,.5f,0f),Vector3(-.5f,.5f,0f)),
            triangleIndices=listOf(0,1,2,0,2,3),
            uv0=listOf(Vector2(0f,0f),Vector2(1f,0f),Vector2(1f,1f),Vector2(0f,1f))),
        BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(.5f,.5f,.005f)), "V87Glint")
    private val nodes=mutableListOf<ModelEntity>()
    private fun glow(parent:Entity,id:String,p:Vector3,w:Float,color:Color4,flat:Boolean=false) {
        val mat=UnlitMaterial.create(BlendingMode.ADD).apply {
            setDepthTest(true)
            setDepthWrite(false)
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setBaseColorTexture(texture)
            setBaseColor(color)
        }
        val e=ModelEntity(quad,mat)
        parent.addChild(e)
        e.setName(id)
        e.place(p)
        e.scaleTo(w)
        if(flat)e.rotEuler(-90f,0f,0f)
        nodes.add(e)
    }
    // V87 saloon.js glow sprites. Match the parent used by the point lights.
    fun attachSaloon(room:Entity) {
        fun flare(id:String,x:Float,y:Float,z:Float,w:Float,c:Color4) =
            glow(room,id,Vector3(x,y,z),w,c)
        val pendant=Color4(1f,.49102f,.11697f,.29f)
        flare("BarPendantLeft",-2.48f,2.485f,1.55f,.83f,pendant)
        flare("BarPendantCounter",-2.55f,2.395f,-.7f,.83f,pendant)
        flare("BarPendantRight",2.65f,2.535f,.88f,.83f,pendant)
        flare("BarPendantBooth",0f,2.475f,-1.93f,.83f,pendant)
        flare("BarTable",0f,1f,-2f,.72f,Color4(1f,.56471f,.1912f,.54f))
        for(sign in listOf(-1,1)){
            flare("Pier$sign",sign*3.02f,3.73f,-9f,1.12f,Color4(1f,.77582f,.48515f,.4f))
            for(i in 0..2)flare("Dock${sign}_$i",sign*(2.5f+i*.43f),1.145f,-5.78f,.62f,Color4(1f,.60383f,.23074f,.34f))
        }
    }
    fun attach(lamp:Entity,projector:Entity) {
        glow(lamp,"FlamePSF",Vector3(0f,.108f,.051f),.162f,Color4(1f,.753f,.451f,.56f))
        glow(lamp,"WarmSpill",Vector3(0f,.003f,.045f),.472f,Color4(.72f,.256f,.042f,.72f),true)
        glow(projector,"LensSpill",Vector3(0f,.003f,.045f),.377f,Color4(.389f,.197f,.062f,.55f),true)
    }
    private var dust:MeshResource?=null
    private val dustBounds by lazy {
        BoundingBox(center=Vector3(0f,1.88f,.2f),halfExtent=Vector3(3.4f,1.2f,3f))
    }
    private val seeds by lazy {
        // Same random stream as V87, after the three coordinates of each dock star.
        var state=71
        fun rand():Double {
            state=1664525*state+1013904223
            return state.toUInt().toDouble()/4294967296.0
        }
        repeat(1350*3){rand()}
        List(110){Vector3(((rand()-.5)*6.4).toFloat(),(.88+rand()*1.92).toFloat(),(-2.5+rand()*5.4).toFloat())}
    }
    private val dustUV by lazy {List(110){listOf(Vector2(0f,0f),Vector2(1f,0f),Vector2(1f,1f),Vector2(0f,1f))}.flatten()}
    private val dustIndices by lazy {List(110){i->val n=i*4;listOf(n,n+1,n+2,n,n+2,n+3)}.flatten()}
    fun drift(parent:Entity,clock:Float) {
        val vertices=ArrayList<Vector3>(440)
        val r=.029f
        seeds.forEachIndexed{i,p->
            val ph=i*.73f+clock*.42f
            val x=p.x+kotlin.math.sin(ph)*.09f
            val y=.85f+(p.y-.85f+clock*.032f*(.6f+(i%5)*.14f))%2.05f
            val z=p.z+kotlin.math.cos(ph*.8f)*.09f
            vertices.add(Vector3(x-r,y-r,z));vertices.add(Vector3(x+r,y-r,z))
            vertices.add(Vector3(x+r,y+r,z));vertices.add(Vector3(x-r,y+r,z))
        }
        val data=MeshModel(positions=vertices,triangleIndices=dustIndices,uv0=dustUV)
        val old=dust
        if(old!=null){old.replaceWithMeshModel(data,dustBounds);return}
        val mesh=MeshResource.createWithMeshModel(data,dustBounds,"BarDust")
        dust=mesh
        val material=UnlitMaterial.create(BlendingMode.ADD).apply{
            setDepthTest(true);setDepthWrite(false);setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE);setBaseColorTexture(texture)
            setBaseColor(Color4(1f,.68669f,.33245f,.34f))
        }
        val e=ModelEntity(mesh,material)
        parent.addChild(e);e.setName("BarDust");nodes.add(e)
    }
    fun close(){nodes.forEach{it.destroy(true)};nodes.clear();dust?.close();quad.close()}
}
