package com.starcabin.spatial.model

import kotlin.math.*

internal data class DoorPose(val center:V,val width:Float,val height:Float,val yaw:Float) {
    fun rim(eye:V,finger:V):Boolean {
        val c=cos(yaw); val s=sin(yaw)
        fun depth(p:V)=p.x*s+p.z*c
        val delta=finger-center
        val ray=finger-eye
        // A distant pinch selects the visible ellipse along the eye-to-fingertip ray.
        val t=-depth(eye-center)/depth(ray)
        val q=when {
            abs(depth(delta))<.10f -> delta
            t in 1f..9f -> eye-center+ray*t
            else -> return false
        }
        return hypot((q.x*c-q.z*s)*2/width,q.y*2/height) in .82f..1.18f
    }
}

// Built off the render thread. Every cell must have a measured floor and clear headroom.
// A dropped patch or a hole in the scan is never treated as empty space.
internal class GateRoom(origin:V) {
    private val ox=floor(origin.x/CELL).toInt()-N/2
    private val oz=floor(origin.z/CELL).toInt()-N/2
    private val ground=FloatArray(N*N){Float.NEGATIVE_INFINITY}
    private val obstacle=FloatArray(N*N){Float.POSITIVE_INFINITY}
    private var floors=0
    val ready get()=floors>=180
    private fun index(x:Float,z:Float):Int {
        val i=floor(x/CELL).toInt()-ox; val j=floor(z/CELL).toInt()-oz
        return if(i in 0 until N && j in 0 until N)j*N+i else -1
    }
    // Clip each edge to a row in XZ. A wall can have zero projected area, so
    // include every touched cell for obstacles but require floor at cell centres.
    private var lo=0f
    private var hi=0f
    private fun edge(a:V,b:V,z0:Float,z1:Float){
        if(a.z>z1||b.z<z0)return
        if(a.z==b.z){
            lo=minOf(lo,a.x,b.x);hi=maxOf(hi,a.x,b.x)
        }else{
            val slope=(b.x-a.x)/(b.z-a.z)
            val left=a.x+slope*(max(a.z,z0)-a.z)
            val right=a.x+slope*(min(b.z,z1)-a.z)
            lo=minOf(lo,left,right);hi=maxOf(hi,left,right)
        }
    }
    fun face(a:V,b:V,c:V,isFloor:Boolean) {
        if(a.z>b.z){face(b,a,c,isFloor);return}
        if(b.z>c.z){face(a,c,b,isFloor);return}
        val from=max(0,floor(a.z/CELL).toInt()-oz)
        val to=min(N-1,floor(c.z/CELL).toInt()-oz)
        val h=if(isFloor)maxOf(a.y,b.y,c.y) else minOf(a.y,b.y,c.y)
        for(row in from..to){
            val z0=(oz+row+if(isFloor).5f else 0f)*CELL
            val z1=if(isFloor)z0 else z0+CELL
            if(a.z>z1||c.z<z0)continue
            lo=Float.POSITIVE_INFINITY;hi=Float.NEGATIVE_INFINITY
            edge(a,b,z0,z1);edge(a,c,z0,z1);edge(b,c,z0,z1)
            if(lo>hi)continue
            val x0=if(isFloor)ceil(lo/CELL-.5001f) else floor(lo/CELL)
            val x1=if(isFloor)floor(hi/CELL-.4999f) else floor(hi/CELL)
            for(x in max(0,x0.toInt()-ox)..min(N-1,x1.toInt()-ox)){
                val k=row*N+x
                if(isFloor){
                    if(!ground[k].isFinite())floors++
                    ground[k]=max(ground[k],h)
                }else obstacle[k]=min(obstacle[k],h)
            }
        }
    }
    private fun fit(p:DoorPose,x:Float,z:Float,s:Float,c:Float):DoorPose? {
        val k=index(x,z)
        if(k<0 || !ground[k].isFinite())return null
        val y=ground[k]
        val top=y+p.height+.09f
        // Cover a thick oriented frame and a short landing on BOTH sides.
        val end=ceil((p.width*.5f+.09f)/STEP).toInt()
        for(i in -end..end){
            val side=i*STEP
            val reach=if(abs(side)<.39f)12 else 4
            for(j in -reach..reach){
                val d=j*STEP
                val q=index(x+c*side+s*d,z-s*side+c*d)
                if(q<0 || abs(ground[q]-y)>.065f || obstacle[q]<top)return null
            }
        }
        return p.copy(center=V(x,y+p.height*.5f,z))
    }
    fun solve(p:DoorPose,adjust:Boolean=true):DoorPose? {
        val s=sin(p.yaw);val c=cos(p.yaw)
        val x=p.center.x;val z=p.center.z
        fit(p,x,z,s,c)?.let{return it}
        if(adjust)for(r in 1..10)for(i in 0 until 6*r){
            val theta=(i*PI/(3*r)).toFloat()
            fit(p,x+sin(theta)*CELL*r,z+cos(theta)*CELL*r,s,c)?.let{return it}
        }
        return null
    }
    // Search only when opening. A re-grab must preserve the player's chosen size.
    fun opening(eye:V,yaw:Float):DoorPose? {
        for(turn in 0..8){
            for(sign in if(turn==0) intArrayOf(1) else intArrayOf(1,-1)){
                val angle=yaw+sign*turn*.19f
                val c=cos(angle);val s=sin(angle)
                val fwd=V(-s,0f,-c)
                val side=V(c,0f,-s)
                val front=DoorPose(eye+fwd*1.36f,1.66f,2.10f,angle)
                if(turn==0)solve(front)?.let{return it}
                for(w in floatArrayOf(1.66f,1.32f,1.03f)){
                    val pose=front.copy(width=w,height=if(w<1.1f)1.96f else 2.10f)
                    for(d in floatArrayOf(1.35f,1.12f,1.58f,.96f,1.8f,.78f,2.1f,2.4f)){
                        for(offset in 0..10){
                            val x=(if(offset%2==0)1 else -1)*((offset+1)/2)*.09f
                            val at=eye+fwd*d+side*x
                            fit(pose,at.x,at.z,s,c)?.let{return it}
                        }
                    }
                }
            }
        }
        return null
    }
    private companion object {
        const val N=224
        const val CELL=.06f
        const val STEP=.04f
    }
}
