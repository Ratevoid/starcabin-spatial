package com.starcabin.spatial.model

import kotlin.math.*

/** Input is the index pad in local dial coordinates (metres, Z out of the glass). */
internal class WristCatch {
    private var last=-1L
    private var armed=false
    private var locked=false
    private var freeFrames=0
    var depth=0f
        private set
    var elapsed=0f
        private set
    var unfolded=false
        private set
    var closing=false
        private set
    val busy get()=closing||unfolded&&elapsed<1.7f
    val angle get():Float {
        if(!unfolded)return 0f
        if(closing)return 113f*(1f-ease(elapsed/.46f))
        val t=max(0f,elapsed-.075f)
        val u=ease(t/.38f)
        return 113f*u+14f*sin(PI.toFloat()*u)+if(t>.38f)2.7f*sin((t-.38f)*24f)*exp(-9f*(t-.38f)) else 0f
    }
    val seam get()=if(!unfolded)0f else if(closing)1f-ease((elapsed-.32f)/.39f) else ease((elapsed-.42f)/.47f)
    val width get()=if(closing)1f-ease(elapsed/.58f) else .009f*seam+.991f*ease((elapsed-.69f)/.95f)
    fun advance(dt:Float){
        if(!unfolded)return
        elapsed+=dt.coerceIn(0f,.125f)
        if(closing&&elapsed>.74f){unfolded=false;closing=false;elapsed=0f}
    }
    fun toggle(){
        if(busy)return
        closing=unfolded;unfolded=true;elapsed=0f
    }
    fun lost(){depth=0f;armed=false;freeFrames=0}
    fun sample(stamp:Long,p:V?):Boolean {
        if(p==null||!p.x.isFinite()||!p.y.isFinite()||!p.z.isFinite()){lost();return false}
        if(stamp<=last)return false
        if(stamp-last>180L)lost()
        last=stamp
        val gap=p.z-.0174f
        val radial=hypot(p.x-.0384f,p.y)
        if(locked){
            if(gap>.014f||radial>.025f){
                depth=0f
                if(++freeFrames>=2){locked=false;freeFrames=0}
            }else freeFrames=0
            return false
        }
        if(radial>.016f || gap<-.020f || gap>.085f || busy){lost();return false}
        if(gap>.004f)armed=true
        if(!armed)return false
        depth=(-gap).coerceIn(0f,.004f)
        if(depth<.00392f)return false
        locked=true;armed=false;return true
    }
    companion object {
        fun ease(x:Float):Float {val t=x.coerceIn(0f,1f);return t*t*(3f-2f*t)}
    }
}
