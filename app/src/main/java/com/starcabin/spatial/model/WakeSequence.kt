package com.starcabin.spatial.model

/** Metres in desk space. A tracked hand must enter from above on the same side. */
internal class WakeSequence {
    var age=0f; private set
    var time=-1f; private set
    var depth=0f; private set
    val waiting get()=time<0f
    val finished get()=time>=11.2f
    val available get()=waiting && age>=2.48f
    private val above=BooleanArray(2)
    private var tap=-1f
    fun tap() { if(available && tap<0f) tap=0f }
    private fun touch(i:Int,p:V?):Float {
        if(p==null || !p.y.isFinite() || p.y !in .004f.. .16f ||
            !((p.x-X)*(p.x-X)+(p.z-Z)*(p.z-Z)<.031f*.031f)) {
            above[i]=false
            return 0f
        }
        if(p.y>.042f) above[i]=true
        // The tracked joint lies slightly inside the finger pad.
        return if(above[i])((.038f-p.y)/TRAVEL).coerceIn(0f,1f) else 0f
    }
    fun advance(seconds:Float,left:V?,right:V?,skyReady:Boolean) {
        // Timeline samples are absolute poses. Do not lose time between slow frames.
        val dt=if(seconds.isFinite()) seconds.coerceIn(0f,1f) else 0f
        age+=dt
        if(waiting) {
            if(!available)return
            if(tap>=0f)tap+=dt
            depth=maxOf(touch(0,left),touch(1,right),ramp(tap,0f,.19f))
            if(depth>=.85f) { depth=1f; time=0f }
        } else {
            time=(time+dt).coerceAtMost(if(skyReady)11.2f else 2.44f)
            depth=1f-ramp(time,.48f,.8f)*.57f
        }
    }
    val lift get()=ramp(age,1.36f,2.4f)*(1f-ramp(time,3.3f,4.13f))
    val console get()=ramp(time,.83f,2.72f)
    val open get()=ramp(time,2.58f,6.45f)
    fun leaf(i:Int):Float {
        val x=.28f+.557f*i
        return x+(1.96f-x)*ramp(time,2.58f+i*.29f,6.45f)
    }
    companion object {
        const val X=.064f
        const val Z=.09f
        const val TRAVEL=.006f
        fun ramp(t:Float,a:Float,b:Float):Float {
            val u=((t-a)/(b-a)).coerceIn(0f,1f)
            return u*u*(3f-2f*u)
        }
    }
}
