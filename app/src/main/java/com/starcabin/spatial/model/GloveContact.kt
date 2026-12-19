package com.starcabin.spatial.model

/** The wrist and the five metacarpal anchors are never IK targets. All units
 * are metres. Contact corrections apply only to the rendered distal chains. */
internal object GloveContact {
    private val palm=intArrayOf(1,2,7,12,17,22)
    private val tips=intArrayOf(5,10,15,20,25)
    private val unit=V(1f,1f,1f)
    private fun smooth(t:Float):Float { val x=t.coerceIn(0f,1f);return x*x*(3f-2f*x) }
    fun <T> duplicate(a:List<T?>,b:List<T?>,distance:(T,T)->Float):Boolean {
        for(k in palm){
            val p=a.getOrNull(k)?:return false
            val q=b.getOrNull(k)?:return false
            if(distance(p,q)>.003f)return false
        }
        return true
    }
    fun point(p:PilotAnatomy.Pose,k:Int)=p.wrist+CupHandle.rotate(p.rotation,p.bones.getValue(k).p*p.scale)
    data class Fit(val pose:PilotAnatomy.Pose,val contact:Float)
    fun fit(side:Int,joints:List<V?>,held:CupHandle.Frame?):Fit? {
        val raw=PilotAnatomy.solve(side==0,joints)?:return null
        val mug=held?.takeIf{it.side==side}
        val p=joints.toMutableList()
        var strength=0f
        var changed=false
        if(mug!=null){
            val sign=if(side==0)-1f else 1f
            val load=mug.weight
            val pinch=(joints[5]!!+joints[10]!!)*.5f
            val origin=mug.center+CupHandle.rotate(mug.rotation,CupHandle.anchor(mug.side,mug.precision))
            strength=smooth((.061f-(pinch-origin).length())/.046f)
            fun target(k:Int,goal:V,limit:Float){
                val actual=joints[k]!!
                p[k]=actual+(goal-actual).cap(limit)*strength
                changed=true
            }
            if(mug.precision) {
                // Vertical pinch. Oppose two pads across the upper rail. Leave
                // three free fingers to the player, even at maximum squeeze.
                fun local(k:Int,x:Float,y:Float,z:Float,limit:Float){
                    val v=V(x,y,1.278f+z*sign)*.001f
                    target(k,mug.center+CupHandle.rotate(mug.rotation,v),limit)
                }
                local(3,68f,39f,27f,.012f)
                local(4,63f,54f,17f,.016f)
                local(5,63.25f+.916f*load,69.1f+.8f*load,2f,.028f)
                local(8,96f,89f,18f,.017f)
                local(9,81f,107.14f+.496f*load,11f,.021f)
                local(10,63f+1.7f*load,111.14f-.704f*load,2f,.028f)
            } else {
                val desired=mug.nodes(0f)
                for(end in tips) {
                    val base=end-3
                    // No pulling a straight finger into a fist. The wearer
                    // chooses which fingers actually curl around the handle.
                    val near=smooth((.069f-(joints[base]!!-desired[base]!!).length())/.048f)
                    for(k in end-2..end)target(k,desired[k]!!,(k-base)*.008f*near)
                }
            }
        }
        // The provider may return exactly coincident pinch tips. Resolve the
        // leather thickness symmetrically, keeping the measured midpoint fixed.
        for(i in 0..3)for(j in i+1..4) {
            val a=tips[i];val b=tips[j]
            val width=(if(j==4).0165f else .0195f)*raw.scale
            val gap=p[a]!!-p[b]!!
            if(gap.length()>=width)continue
            val d=if(gap.length()>.003f)gap else p[a-1]!!-p[b-1]!!
            val axis=if(d.length()>.001f)d else p[a-3]!!-p[b-3]!!
            val split=axis*(width*.5f/axis.length().coerceAtLeast(.0001f))
            val mid=(p[a]!!+p[b]!!)*.5f
            p[a]=mid+split;p[b]=mid-split
            changed=true
        }
        if(!changed)return Fit(raw,0f)
        val pose=PilotAnatomy.solve(side==0,p)?:return null
        val pad=(mug?.weight?:0f)*strength
        if(pad==0f)return Fit(pose,strength)
        val bones=pose.bones.toMutableMap()
        fun compress(k:Int,s:V) { bones[k]=bones.getValue(k).copy(size=unit+(s-unit)*pad) }
        compress(5,V(.89f,1.035f,.92f));compress(10,V(.99f,1.045f,.852f))
        if(mug?.precision==false)compress(15,V(.99f,1.045f,.852f))
        return Fit(pose.copy(bones=bones),strength)
    }
}

/** The compositor owns the system layer. Hand over only after a successful
 * switch and one complete render tick. On return, suppress skins first. */
internal class HandLayers {
    private var hidden=false
    private var declined=false
    fun frame(request:Boolean,hide:(Boolean)->Boolean):Boolean {
        if(!request){
            declined=false
            if(hidden && hide(false))hidden=false
            return false
        }
        if(hidden)return true
        if(!declined){
            hidden=hide(true)
            declined=!hidden
        }
        return false
    }
}
