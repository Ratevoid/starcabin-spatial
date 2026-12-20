package com.starcabin.spatial.model

/** Flight profile from V87 earth-launch.js. Distances are km, rates km/s. */
internal class EarthAscent {
    var height=.08f;private set
    var power=0f
    var period=0
    private var entered=false
    val airborne get()=height>.08f
    val orbit get()=height>=85f
    private fun ramp(a:Float,b:Float):Float{
        val t=((height-a)/(b-a)).coerceIn(0f,1f)
        return t*t*(3-2*t)
    }
    private val waiting=ArrayDeque<String>()
    fun step(dt:Float,speechBusy:Boolean=false):String? {
        if(!dt.isFinite()||dt<=0f)return null
        advance(dt)?.let { waiting.addLast(it) }
        return if(speechBusy)null else waiting.removeFirstOrNull()
    }
    private fun advance(dt:Float):String? {
        if(!dt.isFinite()||dt<=0f||orbit)return null
        var remaining=minOf(dt,1f)
        var cue:String?=null
        while(remaining>0f && !orbit){
            val slice=minOf(remaining,1f/60f)
            remaining-=slice
            stepFlight(slice)?.let{cue=it}
        }
        return cue
    }
    private fun stepFlight(dt:Float):String?{
        val thrust=maxOf(power.coerceIn(0f,1f),if(entered).58f else 0f)
        if(thrust<=.02f)return null
        val rate=(.32f+1.24f*ramp(0f,3f)+4.3f*ramp(3f,15f)+6f*ramp(15f,58f))*(.84f+.25f*thrust)
        height=minOf(92f,height+dt.coerceIn(0f,.125f)*rate*(.48f+.85f*thrust))
        if(height>=.85f&&!entered){entered=true;return "earthClimb"}
        if(orbit)return "earthOrbit"
        return null
    }
}
