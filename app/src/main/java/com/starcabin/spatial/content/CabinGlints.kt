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
    fun attach(lamp:Entity,projector:Entity) {
        glow(lamp,"FlamePSF",Vector3(0f,.108f,.051f),.162f,Color4(1f,.753f,.451f,.56f))
        glow(lamp,"WarmSpill",Vector3(0f,.003f,.045f),.472f,Color4(.72f,.256f,.042f,.72f),true)
        glow(projector,"LensSpill",Vector3(0f,.003f,.045f),.377f,Color4(.389f,.197f,.062f,.55f),true)
    }
    fun close(){nodes.forEach{it.destroy(true)};nodes.clear();quad.close()}
}
