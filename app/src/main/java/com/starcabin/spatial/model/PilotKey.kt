package com.starcabin.spatial.model

import kotlin.math.abs

/** Actual pivots in the original instrument's local axes. The GLB check compares all three coordinates. */
internal enum class PilotKey(val center:V, val radius:Float=.0116f) {
    Roof(V(.045f,.026f,.103f),.013f),
    Lamp(V(.072f,.026f,.103f),.013f),
    Receiver(V(.099f,.026f,.103f),.013f),
    Power0(V(-.091f,.047f,-.058f)),
    Power1(V(-.067f,.047f,-.058f)),
    Power2(V(-.043f,.047f,-.058f)),
    Power3(V(-.019f,.047f,-.058f)),
    Brake(V(-.022f,.1567f,.0123f),.012f),
    Preset0(V(-.036f,.015f,.048f)),
    Preset1(V(-.012f,.015f,.048f)),
    Preset2(V(.012f,.015f,.048f)),
    Preset3(V(.036f,.015f,.048f)),
    Tuner(V(.071f,.073f,.05f),.019f);
    val radio get()=ordinal>=Preset0.ordinal
    val preset get()=(ordinal-Preset0.ordinal).takeIf{it in 0..3}
    val power get()=(ordinal-Power0.ordinal).takeIf{it in 0..3}?.let{(it+1)*.25f}
    val rocker get()=ordinal<=Receiver.ordinal
    val outward get()=when {
        rocker -> V(y=1f)
        radio -> V(z=1f)
        else -> V(0f,.555f,.832f)
    }
    /** Continuous fingertip travel along the inclined switch normal. */
    fun travel(p:V):Float {
        val delta=p-center
        val normal=outward
        val depth=delta.y*normal.y+delta.z*normal.z
        if(depth<-.004f || (delta-normal*depth).length()>=radius)return 0f
        val start=if(rocker||this==Brake).017f else .014f
        return ((start-depth)/.007f).coerceIn(0f,1f)
    }
    fun distance(p:V):Float {
        val delta=p-center
        val depth=delta.y*outward.y+delta.z*outward.z
        if(depth < -.004f || depth > if(rocker||this==Brake) .018f else .014f)return Float.MAX_VALUE
        val r=(delta-outward*depth).length()
        return if(r<radius)r else Float.MAX_VALUE
    }
    companion object {
        fun target(id:String)=entries.firstOrNull {id=="Interact_Deck_"+it.name}
    }
}

/** A contiguous poke is one press. Sliding along a row cannot select the neighbouring keys. */
internal class KeyContact {
    var latch:PilotKey?=null
        private set
    fun sample(candidate:PilotKey?,near:Boolean):PilotKey? {
        if(!near)latch=null
        if(latch!=null || candidate==null)return null
        latch=candidate
        return candidate
    }
}
internal class CruiseBrake {
    var saved:Float?=null
        private set
    fun watch(throttle:Float){if(abs(throttle)>.005f)saved=null}
    fun toggle(throttle:Float):Float {
        watch(throttle)
        val resume=saved
        if(resume!=null){saved=null;return resume}
        if(throttle>.005f)saved=throttle
        return 0f
    }
}
