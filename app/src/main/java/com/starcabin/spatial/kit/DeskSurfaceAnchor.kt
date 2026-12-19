package com.starcabin.spatial.kit

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldTrackingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.starcabin.spatial.model.CabinFit
import com.starcabin.spatial.model.CabinPlane
import com.starcabin.spatial.model.V
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2

private const val TAG = "StarCabinDeskAnchor"

data class DeskSurface(
    val center: Vector3,
    val yawDegrees: Float,
    val width: Float,
    val depth: Float,
    val detected: Boolean,
    val frameX:Float=1f,
    val frameY:Float=1f,
    val headerRise:Float=.47f,
    val fitNote:String="虚拟台 · 勿倚靠",
)

/** Resolve one snapshot per calibration, in the current recentered stage frame. */
class DeskSurfaceAnchor(
    private val stageRoot:Entity,
    private val scope:CoroutineScope,
    private val timeoutMs:Long=2400L,
    private val getEye:()->Vector3?={null},
    private val onResolved:(DeskSurface)->Unit,
) {
    private val planes=ConcurrentHashMap<String,PlaneAnchor>()
    private var subscription:Cancellable?=null
    private var timeoutJob:Job?=null
    private var generation=0

    fun start(){
        subscription=runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                val id=update.anchor.anchorUUID.toString()
                if(update.event==AnchorUpdate.Event.REMOVED)planes.remove(id) else planes[id]=update.anchor
            }
        }.onFailure{Log.w(TAG,"No plane updates",it)}.getOrNull()
        runCatching{PlaneTrackingManager.start()}.onFailure{Log.w(TAG,"No plane tracking",it)}
        recalibrate()
    }

    private fun Vector3.v()=V(x,y,z)
    private fun read(a:PlaneAnchor):CabinPlane? {
        val tag=a.semantics.name
        if(tag=="TABLE" && a.planeOrientation!=PlaneOrientation.HORIZONTAL_UPWARD)return null
        if(tag !in setOf("TABLE","WALL","WINDOW","CEILING","DOOR","OPENING"))return null
        val tr=a.transform
        val origin=tr.position
        val scale=tr.scale
        fun local(v:Vector3):V{
            val r=tr.quaternion.rotateVector(Vector3(v.x*scale.x,v.y*scale.y,v.z*scale.z))
            return stageRoot.convertPositionFrom(Vector3(origin.x+r.x,origin.y+r.y,origin.z+r.z),null).v()
        }
        val c=stageRoot.convertPositionFrom(origin,null).v()
        val axis=local(Vector3(1f,0f,0f))-c
        if(axis.x*axis.x+axis.z*axis.z<.001f)return null
        val yaw=Math.toDegrees(atan2(-axis.z.toDouble(),axis.x.toDouble())).toFloat()
        val extent=a.boundingBoxSize
        var center=c
        var width=extent.x;var height=extent.y
        var mesh=emptyList<V>()
        if(tag=="TABLE" && a.vertices.size>=3){
            val pts=a.vertices.map(::local)
            if(pts.any{abs(it.y-c.y)>.025f})return null
            val flat=pts.map{CabinFit.turn(it-c,-yaw)}
            val x=flat.minOf{it.x};val z=flat.minOf{it.z}
            width=flat.maxOf{it.x}-x;height=flat.maxOf{it.z}-z
            center=c+CabinFit.turn(V(x+width/2,0f,z+height/2),yaw)
            val ids=a.indices
            if(ids.size%3!=0 || ids.any{it !in pts.indices})return null
            mesh=ids.map{pts[it]}
        }
        return CabinPlane(a.anchorUUID.toString(),tag,center,width,height,yaw,mesh)
    }

    fun recalibrate(){
        val version=++generation
        timeoutJob?.cancel()
        timeoutJob=scope.launch{
            delay(timeoutMs)
            if(version!=generation)return@launch
            val snapshot=planes.toMutableMap()
            // Use the most recent complete snapshot if available, including removals.
            if(PlaneTrackingManager.state==TrackingState.RUNNING){
                runCatching{ kotlinx.coroutines.withTimeoutOrNull(650L){ PlaneTrackingManager.loadAllAnchors() } }
                    .getOrNull()?.let { loaded->
                        snapshot.clear()
                        loaded.forEach{snapshot[it.anchorUUID.toString()]=it}
                    }
            }
            if(version!=generation)return@launch
            val eye=getEye()?.v()?.takeIf{it.length().isFinite()}?:V(0f,1.5f,0f)
            val candidates=snapshot.values.mapNotNull{runCatching{read(it)}.getOrNull()}
            val plan=CabinFit.solve(eye,candidates)
            val p=plan.p
            val t=plan.table
            val result=DeskSurface(Vector3(p.x,p.y,p.z),plan.yaw,t?.width?:1.14f,t?.depth?:.62f,
                t!=null,plan.frameX,plan.frameY,plan.headerRise,plan.note)
            Log.i(TAG,"ROOM_FIT planes="+candidates.size+" "+plan.note+" frame="+plan.frameX+"x"+plan.frameY)
            onResolved(result)
            val selected=t?.let{snapshot[it.id]}?:return@launch
            runCatching{
                WorldTrackingManager.createAnchor(position=selected.transform.position,
                    rotation=selected.transform.quaternion.let{q->
                        val forward=q.rotateVector(Vector3(1f,0f,0f))
                        EulerAngles(0f,Math.toDegrees(atan2(-forward.z.toDouble(),forward.x.toDouble())).toFloat(),0f)
                    },name="StarCabinDeskAnchor")
            }.onFailure{Log.d(TAG,"Optional anchor skipped",it)}
        }
    }

    fun stop(){
        generation++
        timeoutJob?.cancel()
        subscription?.cancel()
        planes.clear()
        runCatching{PlaneTrackingManager.stop()}
    }

    companion object {
        val DEFAULT_SEATED=DeskSurface(Vector3(0f,1.09f,-.59f),0f,1.14f,.62f,false)
    }
}
