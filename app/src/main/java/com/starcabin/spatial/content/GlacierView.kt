package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.*
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.*

/** Static body coordinates feed adaptive geometry. Only the final projection
 * is shortened to fit the headset depth range. It preserves every sight line.
 * Sample the next patch on a worker, upload it on the scene thread. */
internal class GlacierView(private val root:Entity) {
    private data class Patch(val eye:SpacePoint,val scale:Double,val model:MeshModel)
    private val bounds=BoundingBox(Vector3(0f,0f,0f),Vector3(214f,214f,214f))
    private val worker=Executors.newSingleThreadExecutor { r->Thread(r,"EuropaTerrain").apply{isDaemon=true} }
    private var mesh:MeshResource?=null
    private var entity:ModelEntity?=null
    private var loaded:Patch?=null
    private var pending:Future<Patch>?=null
    fun close(){
        worker.shutdownNow()
        entity?.let{root.removeChild(it);it.destroy(true)}
        entity=null;loaded=null;mesh=null
    }
    private fun SpacePoint.vec()=Vector3(x.toFloat(),y.toFloat(),z.toFloat())
    fun update(eye:SpacePoint){
        pending?.takeIf{it.isDone}?.let{
            val p=it.get()
            pending=null
            val current=mesh
            if(current==null){
                val resource=MeshResource.createWithMeshModel(p.model,bounds,"EuropanLithosphere")
                val mat=PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply{
                    setBaseColor(Color4(.67f,.81f,.96f,1f))
                    setRoughness(.82f);setMetallic(.04f)
                }
                entity=ModelEntity(resource,mat).apply{
                    components.set(TransformComponent())
                    setName("EuropaSurface")
                    root.addChild(this)
                }
                mesh=resource
            }else current.replaceWithMeshModel(p.model,bounds)
            loaded=p
        }
        val p=loaded
        val d=(p?.eye?:eye)-eye
        val scale=p?.scale?:1.0
        if(pending==null&&(p==null||d.length()>max(1.3,1.65/scale))){
            pending=worker.submit<Patch>{sample(eye)}
        }
        if(p!=null) entity?.place((d*min(scale,22.0/max(1e-7,d.length()))).vec())
    }
    private fun ratio(d:Double)=if(d<74.0)1.0 else (74+108*(1-1/(1+ln(d/74)*.33)))/d
    private fun sample(eye:SpacePoint):Patch{
        val local=Site.camp.project(eye)+POLE*RADIUS
        val alt=local.length()-RADIUS
        val f=Frame(local.unit())
        val h=max(.5,alt-f.n.ground())
        val step=(h*.012).coerceIn(.32,14400.0)
        val edge=RADIUS*min(1.63,acos(RADIUS/(RADIUS+max(0.0,alt)))+.211)
        val axis=ArrayList<Double>();axis.add(0.0)
        var r=0.0
        while(r<edge){r+=max(step,r*.17);axis.add(min(r,edge))}
        val m=axis.size-1;val size=2*m+1
        val distances=DoubleArray(size){ j->if(j<m)-axis[m-j] else axis[j-m] }
        val grid=ArrayList<SpacePoint>(size*size)
        val vertices=ArrayList<Vector3>(size*size);val normals=ArrayList<Vector3>(size*size)
        val colors=ArrayList<Color4>(size*size)
        val indices=ArrayList<Int>(24*m*m)
        for(z in distances){
            if(Thread.interrupted())throw InterruptedException()
            for(x in distances){
                val length=hypot(x,z)
                val theta=length/RADIUS
                val n=f.n*cos(theta)+(f.e*x+f.b*z)*(sin(theta)/max(1e-12,length))
                val q=n*(RADIUS+n.ground())
                val delta=Site.camp.rotate(q-local)
                grid.add(q)
                vertices.add((delta*ratio(delta.length())).vec())
            }
        }
        for(j in 0 until size)for(i in 0 until size){
            val k=j*size+i
            if(i<2*m&&j<2*m){
                indices.add(k);indices.add(k+size);indices.add(k+1)
                indices.add(k+1);indices.add(k+size);indices.add(k+size+1)
            }
            val east=grid[if(i<2*m)k+1 else k]-grid[if(i>0)k-1 else k]
            val aft=grid[if(j<2*m)k+size else k]-grid[if(j>0)k-size else k]
            val normal=aft.cross(east).unit()
            normals.add(Site.camp.rotate(normal).vec())
            val q=grid[k]
            val factor=((normal.dot(q.unit())-.2)*1.3).coerceIn(.12,1.0)
            val rock=Globe.noise(q.z,q.x,q.y,115000.0)
            val value=((.61+rock*.18+(q.length()-RADIUS)*.000037)*factor).coerceIn(.05,.96).toFloat()
            colors.add(Color4(.7f*value*value,.84f*value,.20f+.72f*value,1f))
        }
        return Patch(eye,ratio(h),MeshModel(positions=vertices,triangleIndices=indices,normals=normals,colors=colors))
    }
}
