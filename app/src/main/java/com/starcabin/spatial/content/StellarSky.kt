package com.starcabin.spatial.content

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.Matrix
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A far-field projection, registered to the same view matrices as EarthV87.
// The original stellar coordinates are independent of head translation.
internal class StellarSky(private val parent:Entity) {
    private val tiles=mutableListOf<Pair<Entity,MeshResource>>()
    private val mat=UnlitMaterial.create(BlendingMode.ADD).apply {
        setCullingMode(MaterialCullingMode.NONE)
        setDepthTest(true)
        setDepthWrite(false)
        setApplyToneMapping(false)
    }
    private var tex:TextureResource?=null
    private var last=-1f
    private var closed=false
    suspend fun attach(ctx:Context){
        val image=withContext(Dispatchers.IO){
            ctx.assets.open("v87/stellar.png").use { requireNotNull(BitmapFactory.decodeStream(it)) }
        }
        if(closed){image.recycle();return}
        val texture=TextureResource.create(image)
        tex=texture
        mat.setBaseColorTexture(texture)
        val side=image.width/3
        val axes=listOf(intArrayOf(0,0,-1),intArrayOf(1,0,0),intArrayOf(0,0,1),intArrayOf(-1,0,0),intArrayOf(0,1,0),intArrayOf(0,-1,0))
        val r=56f
        for((i,v) in axes.withIndex()){
            val verts=mutableListOf<Vector3>()
            val uv=mutableListOf<Vector2>()
            val view=FloatArray(16)
            Matrix.setLookAtM(view,0,0f,0f,0f,v[0].toFloat(),v[1].toFloat(),v[2].toFloat(),0f,if(i<4)1f else 0f,v[1].toFloat())
            for((a,b) in listOf(-1 to -1,1 to -1,1 to 1,-1 to 1)){
                fun axis(k:Int)=r*(view[4*k]*a+view[4*k+1]*b)
                verts.add(Vector3(axis(0),axis(1),axis(2)))
                uv.add(Vector2((i%3+.5f+a*(.5f-.5f/side))/3f,1f-(i/3+.5f+b*(.5f-.5f/side))/2f))
            }
            val mesh=MeshResource.createWithMeshModel(MeshModel(positions=verts,triangleIndices=listOf(0,1,2,0,2,3),uv0=uv),
                BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(r+.1f,r+.1f,r+.1f)),"StarFace"+i)
            val node=ModelEntity(mesh,mat)
            node.place(Vector3(r*v[0],r*v[1],r*v[2]))
            parent.addChild(node)
            tiles.add(node to mesh)
        }
        android.util.Log.i("StarCabinScene","STELLAR_SKY faces="+tiles.size+" side="+side)
    }
    fun exposure(amount:Float){
        if(amount==last)return
        last=amount
        mat.setBaseColor(Color4(amount,amount,amount,1f))
    }
    fun close(){
        closed=true
        tiles.forEach{(e,m)->e.destroy(true);m.close()}
        tiles.clear()
        tex?.close()
        tex=null
    }
}

