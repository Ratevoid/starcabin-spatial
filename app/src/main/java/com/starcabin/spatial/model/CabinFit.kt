package com.starcabin.spatial.model

import kotlin.math.*

/** Stage metres. The x axis runs along the measured plane, positive z towards the pilot. */
internal data class CabinPlane(val id:String,val tag:String,val p:V,val width:Float,val depth:Float,
                               val yaw:Float=0f, val mesh:List<V> = emptyList())
internal data class CabinPlan(val p:V,val yaw:Float,val table:CabinPlane?,val frameX:Float,
                              val frameY:Float,val headerRise:Float,val warnings:List<String>,val reach:Float) {
    val note get() = (if(table==null)"虚拟台 · 勿倚靠" else "桌面已对齐") +
        warnings.joinToString(""){" · $it"}
}

internal object CabinFit {
    // wake_kit/Inlay is 1154 x 624 mm. Leave a margin beyond its outer edge.
    const val X=.59f
    const val Z=.33f
    const val FRONT=1.56f
    const val GLASS=1.678f
    fun turn(v:V,yaw:Float):V {
        val a=yaw*PI.toFloat()/180f
        return V(cos(a)*v.x+sin(a)*v.z,v.y,-sin(a)*v.x+cos(a)*v.z)
    }
    private fun valid(v:V)=v.x.isFinite() && v.y.isFinite() && v.z.isFinite()
    private data class Pick(val plane:CabinPlane,val p:V,val yaw:Float,val score:Float)

    // Clip the measured triangle soup against the console footprint. A concave
    // desk can have all four bounding-box corners and still lack central support.
    private fun supports(t:CabinPlane,p:V,yaw:Float):Boolean {
        if(t.mesh.isEmpty())return true // extent-only scan, reported separately
        var area=0f
        for(face in t.mesh.chunked(3)){
            if(face.size!=3 || !face.all(::valid))return false
            var poly=face.map{turn(it-p,-yaw)}
            for(axis in 0..3){
                if(poly.isEmpty())break
                fun edge(q:V)=when(axis){0->X-q.x;1->X+q.x;2->Z-q.z;else->Z+q.z}
                val next=ArrayList<V>(6)
                var a=poly.last()
                for(b in poly){
                    val d=edge(a);val e=edge(b)
                    if((d<0)!=(e<0))next.add(a+(b-a)*(d/(d-e)))
                    if(e>=0)next.add(b)
                    a=b
                }
                poly=next
            }
            if(poly.size<3)continue
            for(i in 2 until poly.size){
                val a=poly[i-1]-poly[0];val b=poly[i]-poly[0]
                area+=abs(a.x*b.z-b.x*a.z)*.5f
            }
        }
        return abs(area-4*X*Z)<.0002f
    }

    fun solve(eye:V,input:List<CabinPlane>):CabinPlan {
        require(valid(eye))
        val planes=input.filter{valid(it.p)&&it.yaw.isFinite() && it.width in .03f..40f && it.depth in .03f..40f}
        val tables=planes.filter{it.tag=="TABLE"}
        val warnings=mutableListOf<String>()
        val choices=mutableListOf<Pick>()
        for(t in tables){
            if((eye.y-t.p.y) !in .27f.. .61f)continue
            for(i in 0..3){
                val yaw=((t.yaw+90f*i+540f)%360f)-180f
                if(abs(yaw)>35f)continue
                val w=(if(i%2==0)t.width else t.depth)*.5f-X
                val d=(if(i%2==0)t.depth else t.width)*.5f-Z
                if(w<0 || d<0)continue
                val c=turn(t.p-eye,-yaw)
                val x=c.x.coerceIn(-w,w)
                val z=(c.z+.59f).coerceIn(-d,d)
                val off=V(c.x-x,c.y,c.z-z)
                if(abs(off.x)>.105f || -off.z !in .47f.. .69f)continue
                val p=eye+turn(off,yaw)
                if(!supports(t,p,yaw))continue
                val score=abs(off.x)*3+abs(off.z+.59f)*2+abs(off.y+.43f)+abs(yaw)*.003f+
                    (if(t.mesh.isEmpty()).08f else 0f)
                choices.add(Pick(t,p,yaw,score))
            }
        }
        val pick=choices.minWithOrNull(compareBy<Pick>{it.score}.thenBy{it.plane.id})
        val yaw=pick?.yaw?:0f
        val under=tables.filter{abs(it.p.x-eye.x)<.6f+hypot(it.width,it.depth)/2 &&
            abs(it.p.z-eye.z+.59f)<.33f+hypot(it.width,it.depth)/2 && it.p.y-eye.y in -.61f..-.27f}
        val p=pick?.p?:eye+V(0f,max(-.41f,(under.maxOfOrNull{it.p.y-eye.y}?:-1f)+.08f),-.59f)
        if(pick==null && tables.isNotEmpty())warnings.add("桌面未匹配")
        if(pick?.plane?.mesh?.isEmpty()==true)warnings.add("仅测得外框")
        fun local(v:V)=turn(v-p,-yaw)
        val view=local(eye)
        var sx=1f;var sy=1f;var headroom=Float.POSITIVE_INFINITY
        var door=false;var close=false;var walls=0
        for(w in planes){
            val q=local(w.p)
            if(w.tag=="CEILING"){
                // Scale around the centreline of the window, accounting for the raised header.
                headroom=min(headroom,q.y-.8f-.04f)
                sy=min(sy,headroom/1.085f)
                continue
            }
            if(w.tag !in listOf("WALL","WINDOW","DOOR","OPENING"))continue
            val u=turn(V(w.width*.5f),w.yaw-yaw)
            val a=q-u;val b=q+u
            if(w.tag=="DOOR" || w.tag=="OPENING"){
                // Clip the finite doorway segment against both edges of the view cone.
                fun margin(v:V,s:Float)=GLASS*(view.z-v.z)-
                    s*((v.x-view.x)*(view.z+FRONT)+view.x*(view.z-v.z))
                var lo=0f;var hi=1f
                for(s in listOf(-1f,1f)){
                    val l=margin(a,s);val r=margin(b,s)
                    if(l<0 && r<0)hi=-1f
                    else if(l<0)lo=max(lo,l/(l-r)) else if(r<0)hi=min(hi,l/(l-r))
                }
                if(lo<=hi && min(a.z,b.z)<view.z && q.y+w.depth/2>0f)door=true
                continue
            }
            walls++
            if(abs(u.z)>abs(u.x)){
                // Test the finite wall over the whole run of the sliding shutters.
                val near=max(min(a.z,b.z),-2.46f)
                val far=min(max(a.z,b.z),view.z)
                if(near<=far){
                    fun x(z:Float)=q.x+(z-q.z)*u.x/u.z
                    val l=x(near);val r=x(far)
                    val limit=if(l*r<0)0f else min(abs(l),abs(r))
                    sx=min(sx,(limit-.04f)/2.25f)
                }
            } else if(abs(u.x)>.001f && abs(q.x)<=abs(u.x)){
                val z=q.z-q.x*u.z/u.x
                if(z<view.z && z>-.37f)close=true
            }
        }
        if(walls==0)warnings.add("墙面待扫")
        val rise=(headroom-1.05f*sy).coerceIn(0f,.47f)
        if(door)warnings.add("前方有门，建议换向")
        if(close || sx<.32f || sy<.36f)warnings.add("空间不足，建议换位")
        val button=V(WakeSequence.X,0f,WakeSequence.Z)-view
        return CabinPlan(p,yaw,pick?.plane,sx.coerceIn(.32f,1f),sy.coerceIn(.36f,1f),rise,warnings,
            hypot(button.x,button.z))
    }
}
