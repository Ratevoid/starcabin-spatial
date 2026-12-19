package com.starcabin.spatial.model

/** Derive tangent frames from the original scan triangles. Never smooth across a corner. */
internal object CabinSurface {
    private fun V.cross(v:V)=V(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x)
    private fun V.dot(v:V)=x*v.x+y*v.y+z*v.z
    private fun V.unit()=this*(1f/length().coerceAtLeast(1e-10f))
    data class Basis(val normal:V,val tangent:V,val sign:Float,val flip:Boolean)
    fun basis(a:Mapped,b:Mapped,c:Mapped,eye:V):Basis {
        val u=b.p-a.p;val v=c.p-a.p
        val raw=u.cross(v).unit()
        val flip=raw.dot(eye-a.p)<0f
        val n=if(flip)raw*(-1f) else raw
        val det=(b.u-a.u)*(c.v-a.v)-(c.u-a.u)*(b.v-a.v)
        val sign=if(det<0f)-1f else 1f
        val tangent=if(kotlin.math.abs(det)>1e-11f)((u*(c.v-a.v)-v*(b.v-a.v))*sign).unit() else u.unit()
        return Basis(n,tangent,if(flip)-sign else sign,flip)
    }
}
