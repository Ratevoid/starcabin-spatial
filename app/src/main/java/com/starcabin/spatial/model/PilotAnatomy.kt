package com.starcabin.spatial.model

import kotlin.math.abs
import kotlin.math.sqrt

/** Hand data is expressed in metres. A right-handed orthonormal basis keeps
 * the cuff locked to palm roll even when the forefinger curls towards the thumb. */
internal object PilotAnatomy {
    data class Rotation(val x:Float, val y:Float, val z:Float, val w:Float)
    data class Segment(val p:V, val q:Rotation, val size:V=V(1f,1f,1f))
    data class Pose(val wrist:V, val rotation:Rotation, val scale:Float, val bones:Map<Int,Segment>)

    /** Reuse only an observed pose for the same hand and piece while the
     * dynamics are still holding it. Cached frames never extend their age. */
    class HeldPose {
        private var owner:Piece?=null
        private var observed:Pose?=null
        private var sampledAt=0L
        fun select(fresh:Pose?,held:Piece?,stamp:Long,now:Long):Pose? {
            if(fresh!=null || held==null || !held.live || held!==owner ||
                now-sampledAt !in 0L..525L){
                owner=held
                observed=if(held?.live==true)fresh else null
                sampledAt=stamp
                return fresh
            }
            return observed
        }
    }

    /** Rendering can stall for longer than the sensor cache. Keep the already
     * drawn contact only while the same pinch owns the prop. This never returns
     * a tracking sample and cannot start, prolong, or commit a grab. */
    class ContactContinuity(private val side:Int) {
        private var item:Piece?=null
        private var pinch:Grip?=null
        private var gap=0f
        fun update(held:Piece?,poseAvailable:Boolean,dt:Float):Boolean {
            val current=held?.takeIf{it.live && it.side==side}
            if(poseAvailable){
                item=current; pinch=current?.hold; gap=0f
                return false
            }
            gap+=dt
            if(current!=null && current===item && current.hold===pinch &&
                gap<=Piece.TRACKING_GRACE && current.lost<=Piece.TRACKING_GRACE) return true
            item=null; pinch=null
            return false
        }
    }

    private fun cross(a:V,b:V)=V(a.y*b.z-a.z*b.y, a.z*b.x-a.x*b.z, a.x*b.y-a.y*b.x)
    private fun dot(a:V,b:V)=a.x*b.x+a.y*b.y+a.z*b.z
    private fun unit(a:V)=a*(1f/a.length().coerceAtLeast(.000001f))
    private fun normalized(a:V,w:Float): Rotation {
        val k=1f/sqrt(dot(a,a)+w*w).coerceAtLeast(1e-7f)
        return Rotation(a.x*k,a.y*k,a.z*k,w*k)
    }
    private fun orient(x:V,y:V,z:V):Rotation {
        val t=x.x+y.y+z.z
        return when {
            t>0f -> normalized(V(y.z-z.y,z.x-x.z,x.y-y.x),1f+t)
            x.x>y.y && x.x>z.z -> normalized(V(1f+x.x-y.y-z.z,x.y+y.x,x.z+z.x),y.z-z.y)
            y.y>z.z -> normalized(V(x.y+y.x,1f+y.y-x.x-z.z,y.z+z.y),z.x-x.z)
            else -> normalized(V(x.z+z.x,y.z+z.y,1f+z.z-x.x-y.y),x.y-y.x)
        }
    }
    private fun swing(a:V,b:V):Rotation {
        val e=unit(a);val f=unit(b)
        val w=1f+dot(e,f).coerceIn(-1f,1f)
        if(w<.00001f)return normalized(cross(e,if(abs(e.x)<.8f)V(1f,0f,0f) else V(0f,1f,0f)),0f)
        return normalized(cross(e,f),w)
    }
    val anchors=intArrayOf(1,2,3,4,5,7,8,9,10,12,13,14,15,17,18,19,20,22,23,24,25)
    private val identity=Rotation(0f,0f,0f,1f)
    private fun restAxis(k:Int,sign:Float)=when(k){
        2 -> V(-21f*sign,21f,7f)
        3 -> V(-16f*sign,21f,4f)
        4 -> V(-14f*sign,17f,2f)
        else -> V(0f,1f,0f)
    }
    fun mix(tracking:Pose,fit:Pose,weight:Float):Pose {
        if(weight>=1f)return fit
        if(weight<=0f)return tracking
        fun join(a:V,b:V)=a+(b-a)*weight
        fun turn(a:Rotation,b:Rotation):Rotation {
            val flip=if(a.x*b.x+a.y*b.y+a.z*b.z+a.w*b.w<0f)-1f else 1f
            val u=1f-weight;val v=flip*weight
            return normalized(V(a.x*u+b.x*v,a.y*u+b.y*v,a.z*u+b.z*v),a.w*u+b.w*v)
        }
        // Interpolate in the palm frame to retain phalanx lengths through wrist roll.
        val mapped=tracking.bones.mapValues { (k,a) ->
            val b=fit.bones.getValue(k)
            Segment(join(a.p,b.p),turn(a.q,b.q),join(a.size,b.size))
        }
        return Pose(join(tracking.wrist,fit.wrist),turn(tracking.rotation,fit.rotation),
            tracking.scale+(fit.scale-tracking.scale)*weight,mapped)
    }
    fun solve(left:Boolean, joints:List<V?>, conform:Boolean=false): Pose? {
        if(joints.size<26 || anchors.any { i ->
            val p=joints[i]
            p==null || !p.x.isFinite() || !p.y.isFinite() || !p.z.isFinite()
        })return null
        val wrist=joints[1]!!
        val span=joints[22]!!-joints[7]!!
        val yRaw=(joints[12]!!+joints[17]!!)*.5f-wrist
        // Local +Z is the palm. With the left palm facing the viewer,
        // the thumb lies on the -X side. The right hand mirrors this.
        val sign=if(left)1f else -1f
        val y=unit(yRaw)
        val zRaw=cross(span*sign,y)
        if(yRaw.length() !in .035f.. .159f || zRaw.length() !in .024f.. .13f)return null
        val z=unit(zRaw);val x=unit(cross(y,z))
        val s=if(conform) 1f else (.62f*(zRaw.length()/.065f)+.38f*(yRaw.length()/.0855f)).coerceIn(.79f,1.24f)
        val pts=Array(26){V()}
        for(k in anchors){
            val d=(joints[k]!!-wrist)*(1f/s)
            if (d.length()>.263f)return null
            pts[k]=V(dot(d,x),dot(d,y),dot(d,z))
        }
        val bones=HashMap<Int,Segment>(32)
        bones[1]=Segment(V(),identity)
        for(base in intArrayOf(2,7,12,17,22)){
            var q=identity
            for(k in base..base+3){
                if(k<base+3){
                    val d=pts[k+1]-pts[k]
                    if(d.length() !in .0015f.. .085f)return null
                    // Keep the back seam outside the bend even as the fingertip
                    // reverses direction around the far side of the cup loop.
                    q=if(conform && base!=2) {
                        val along=unit(d)
                        val pad=unit(cross(V(1f,0f,0f),along))
                        orient(cross(along,pad),along,pad)
                    }else swing(restAxis(k,sign),d)
                }
                bones[k]=Segment(pts[k],q)
            }
        }
        return Pose(wrist,orient(x,y,z),s,bones)
    }
}
