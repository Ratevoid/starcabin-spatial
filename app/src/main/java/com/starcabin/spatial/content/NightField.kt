package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

/** Opaque black level for a mixed stage. Stars, the moon, Jupiter and the
 * terrain all remain independent 3D objects closer than this depth. */
internal class NightField(parent:Entity) {
    private val mesh:MeshResource
    private val node:ModelEntity
    init {
        val r=3100f
        val points=listOf(Vector3(r,0f,0f),Vector3(0f,0f,r),Vector3(-r,0f,0f),Vector3(0f,0f,-r),
            Vector3(0f,r,0f),Vector3(0f,-r,0f))
        val indices=(0..3).flatMap {i -> listOf(4,i,(i+1)%4,5,(i+1)%4,i)}
        mesh=MeshResource.createWithMeshModel(MeshModel(positions=points,triangleIndices=indices),
            BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(r,r,r)),"NightBlackLevel")
        val material=UnlitMaterial.create(BlendingMode.OPAQUE).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setBaseColor(Color4(.0012f,.0024f,.0063f,1f))
            setDepthTest(true)
        }
        node=ModelEntity(mesh,material)
        parent.addChild(node)
    }
    fun close(){node.destroy(true);mesh.close()}
}
