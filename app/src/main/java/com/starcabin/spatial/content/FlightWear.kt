package com.starcabin.spatial.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.SkeletonPoseComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.PilotAnatomy
import com.starcabin.spatial.model.V
import com.starcabin.spatial.model.GloveContact
import com.starcabin.spatial.model.CupHandle
import com.starcabin.spatial.model.Piece

/** No animation clip is playing. Update the skinned surfaces once per sensor sample. */
internal class FlightWear(private val root:Entity, private val side:Int) {
    private class Skin(val pose:SkeletonPoseComponent, val keys:List<Int?>, val bind:List<Transform>)
    private val skins=mutableListOf<Skin>()
    private var lastUpdate=Long.MIN_VALUE
    private var hasPose=false
    private val continuity=PilotAnatomy.ContactContinuity(side)
    private var fitting=false
    private var seated=false
    private var underLoad=false
    private var logged=false
    private var failed=false
    init {
        root.enabled=false
        // Both the rig and its ancestor can still be hidden during asset streaming.
        // Default scene traversal skips their children, including the skinned mesh.
        for(target in root.findSkinnedMeshEntity(includeDisabled = true)) {
            val pose=SkeletonPoseComponent()
            target.components.set(pose)
            val names=pose.getJointNames()
            val keys=names.map { it.substringAfterLast("Anchor","").toIntOrNull() }
            val bind=pose.getJointTransforms()
            Log.i("StarCabinScene","FLIGHT_SKIN side=$side names=$names count=${bind.size}")
            if(bind.size==keys.size && keys.any { it!=null })skins+=Skin(pose,keys,bind)
        }
        val keys=skins.flatMap { it.keys }.toSet()
        check(PilotAnatomy.anchors.all { it in keys }) { "Incomplete tracked skin $keys" }
    }
    private fun V.vec()=Vector3(x,y,z)
    private fun PilotAnatomy.Rotation.rotation()=Quat(x,y,z,w)
    fun display(visible:Boolean) { if(root.selfEnabled!=visible)root.enabled=visible }
    // Emulator-only demonstration. Apply the authored skin frames to the same rigs.
    fun demo(wrist:Vector3,rotation:Quat,bones:Map<Int,Transform>,scale:Float){
        root.place(wrist);root.tf()?.setQuaternion(rotation);root.scaleTo(scale)
        for(skin in skins)skin.pose.setJointTransforms(skin.keys.mapIndexed { i,id-> bones[id]?:skin.bind[i] })
        display(true)
    }
    fun track(points:List<V?>?,stamp:Long,held:Piece?,mug:CupHandle.Frame?,dt:Float,preview:Boolean): Boolean {
        if(failed)return false
        if(points!=null && hasPose && lastUpdate==stamp && !fitting && mug==null)return true
        lastUpdate=stamp
        val fit=points?.let{GloveContact.fit(side,it,mug)}
        // The emulator can pause its input stream during capture. Never
        // extrapolate, and never hold a missing pose on the headset.
        val keep=preview && continuity.update(held,fit!=null,dt)
        if(fit==null){
            if(keep && hasPose)return true
            fitting=false;seated=false;underLoad=false;hasPose=false;return false
        }
        val frame=fit.pose
        fitting=mug!=null
        if(mug==null){seated=false;underLoad=false}
        hasPose=runCatching {
            root.place(frame.wrist.vec())
            root.tf()?.setQuaternion(frame.rotation.rotation())
            root.scaleTo(frame.scale)
            for(skin in skins){
                val current=skin.keys.mapIndexed { i,k ->
                    val bone=frame.bones[k]
                    if(bone==null)skin.bind[i] else Transform(bone.p.vec(),bone.q.rotation(),bone.size.vec())
                }
                check(skin.pose.setJointTransforms(current)){"Rejected joint update"}
            }
            if(!seated && mug!=null && fit.contact>.82f) {
                val delta=(frame.wrist-points[1]!!).length()*1000f
                val roots=intArrayOf(2,7,12,17,22).maxOf{ (GloveContact.point(frame,it)-points[it]!!).length() }*1000f
                val gap=(GloveContact.point(frame,5)-GloveContact.point(frame,10)).length()*1000f
                Log.i("StarCabinScene","TRACK_CONTACT side=$side wrist_mm=$delta knuckles_mm=$roots gap_mm=$gap precision=${mug.precision}")
                seated=true
                Log.i("StarCabinScene","HANDLE_SEATED side=$side joints=${frame.bones.size}")
            }
            if(seated && mug!=null && !underLoad && mug.weight>.58f){
                underLoad=true
                Log.i("StarCabinScene","HANDLE_LOAD side=$side weight=${mug.weight} pad=${frame.bones[10]?.size?.z}")
            }else if(mug!=null && underLoad && mug.weight<.095f){
                underLoad=false
                Log.i("StarCabinScene","HANDLE_REST side=$side weight=${mug.weight}")
            }
            if(!logged) {
                Log.i("StarCabinScene","FLIGHT_POSE side=$side joints=${frame.bones.size} scale=${frame.scale}")
                logged=true
            }
            true
        }.getOrElse {
            failed=true
            Log.e("StarCabinScene","FLIGHT_TRACK_ERROR side=$side",it)
            false
        }
        return hasPose
    }
}