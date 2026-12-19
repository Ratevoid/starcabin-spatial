package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.DoorPose
import kotlin.math.*

// Independent world transform. The luminous strands rotate inside the scaled ellipse.
internal class RoomGateView {
    val root=Entity().apply{
        setName("MeridianGate")
        components.set(TransformComponent())
        enabled=false
    }
    private val bounce=PointLightComponent(Color4(.32f,.61f,1f,1f),0f,2.35f)
    init {
        root.addChild(Entity().apply {
            setName("ReflectedIce")
            components.set(TransformComponent())
            place(Vector3(0f,-.65f,.13f))
            components.set(bounce)
        })
    }
    private class Strand(val node:ModelEntity,val mesh:MeshResource,val mat:UnlitMaterial)
    private val strands=mutableListOf<Strand>()
    private fun strand(id:Int,tex:TextureResource){
        val pos=mutableListOf<Vector3>()
        val uv=mutableListOf<Vector2>()
        val indices=mutableListOf<Int>()
        val width=when(id){0->.116f;1->.031f;else->.012f+id*.001f}
        for(i in 0..240){
            val a=(i*PI/120).toFloat()
            val r=1f+.007f*sin(9*a+id)+(.006f+.007f*id)*sin((3+id%3)*a+id*2)
            val z=.014f+.011f*sin(5*a+id*2)
            for(side in -1..1 step 2){
                val d=r+width*side*(.83f+.25f*sin(7*a+id))
                pos.add(Vector3(cos(a)*d,sin(a)*d,z))
                uv.add(Vector2(if(side<0)0f else 1f,.5f+.36f*sin(a*3)))
            }
            if(i>0){
                val j=i*2
                indices.addAll(listOf(j-2,j-1,j,j,j-1,j+1))
            }
        }
        val mesh=MeshResource.createWithMeshModel(MeshModel(positions=pos,triangleIndices=indices,uv0=uv),
            BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(1.16f,1.16f,.05f)),"GateFlux$id")
        val mat=UnlitMaterial.create(BlendingMode.ADD).apply{
            setCullingMode(MaterialCullingMode.NONE)
            setBaseColorTexture(tex);setDepthWrite(false);setDepthTest(true);setApplyToneMapping(false)
        }
        val node=ModelEntity(mesh,mat)
        root.addChild(node)
        strands.add(Strand(node,mesh,mat))
    }
    fun show(p:DoorPose?,blocked:Boolean,time:Float,tex:TextureResource?){
        if(p==null||tex==null){root.enabled=false;return}
        if(strands.isEmpty())repeat(7){strand(it,tex)}
        bounce.intensity=if(blocked)0f else 46f*min(1f,p.width)
        root.place(Vector3(p.center.x,p.center.y,p.center.z))
        root.rotEuler(0f,p.yaw*180f/PI.toFloat(),0f)
        root.scaleVec(p.width*.5f,p.height*.5f,1f)
        for((i,s) in strands.withIndex()){
            s.node.rotEuler(0f,0f,(time*(9f+i*3.4f)*(if(i%2==0)1f else -1f))%360f)
            val power=if(i==0).29f else .86f+.12f*sin(time*2+i)
            s.mat.setBaseColor(when {
                blocked -> Color4(1f,.11f,.045f,power)
                i%2==1 -> Color4(1f,.58f,.19f,power)
                else -> Color4(.39f,.69f,1f,power)
            })
        }
        root.enabled=true
    }
    fun close(){
        root.enabled=false
        for(s in strands){s.node.destroy(true);s.mesh.close();s.mat.close()}
        strands.clear()
    }
}
