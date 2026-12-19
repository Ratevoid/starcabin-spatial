package com.starcabin.spatial.model

import kotlin.math.*

/** World-space inputs in metres. Only a deliberate approach to the other wrist can fire. */
internal class WristSwitch {
    private var armed = false
    private var last = -1L
    private var since = -1L
    private var blocked = false
    private var clearSince = -1L
    var progress = 0f
        private set

    fun sample(time:Long, distance:Float?, clear:Boolean):Boolean {
        // During a slow frame keep the approach, never count the missed time as a hold.
        if (time-last>390) {
            since=-1L
            progress=0f
            clearSince=-1L
        }
        if(!clear || distance==null || !distance.isFinite() || last<0L || time<last || time-last>660) {
            since=-1L
            progress=0f
            armed=false
            clearSince=-1L
        }
        last=time
        if(!clear || distance==null || !distance.isFinite()) return false
        if(distance>.139f) {
            since=-1L
            progress=0f
            if(clearSince<0L) clearSince=time
            if(time-clearSince>=110) {
                armed=true
                blocked=false
            }
        } else if(armed && !blocked && distance<if(since<0L) .078f else .095f) {
            clearSince=-1L
            if(since<0L) since=time
            progress=((time-since)/285f).coerceIn(0f,1f)
            if(progress>=1f) {
                blocked=true
                armed=false
                return true
            }
        } else {
            since=-1L
            clearSince=-1L
            progress=0f
        }
        return false
    }
}

internal enum class Layer { SKY, LAND, DECK, WALL, VAULT, FLOOR, CASEWORK, PORT, STARBOARD, AFT }
internal data class Patch(val band:Int,val layer:Layer)
internal data class Mapped(val p:V,val u:Float,val v:Float)

/** Static projection from the observation point, clipped to the real scanned triangles.
 * The seam is behind the player. Keep each triangle on one side of the texture wrap. */
internal class RoomProjection(val eye:V, yaw:Float, val pulse:V, private val furniture:Boolean=false,
                              private val frameX:Float=1f, private val frameY:Float=1f) {
    private val yawRad=yaw*PI.toFloat()/180f
    val slices=linkedMapOf<Patch,ArrayList<Mapped>>()
    var triangles=0
        private set
    val full get()=triangles>=64000
    val step=.36f
    fun layer(tag:String,p:V,ny:Float):Layer? = if(furniture) when(tag) {
        "SOFA","COUCH","CHAIR","SEAT","BED","STOOL","ARMCHAIR","BENCH","FURNITURE" -> Layer.LAND
        "DESK","TABLE","COFFEE_TABLE" -> Layer.DECK
        "WALL","WINDOW","WALL_ART","CURTAIN","BEAM","COLUMN" -> Layer.WALL
        "CEILING" -> Layer.VAULT
        "FLOOR" -> Layer.FLOOR
        "CABINET","REFRIGERATOR","AIR_CONDITIONER","WASHING_MACHINE" -> Layer.CASEWORK
        else -> null
    } else when (tag) {
        "HUMAN","OPENING","DOOR","STAIRWAY","PLANT","LAMP" -> null
        "FLOOR" -> Layer.DECK
        "CEILING","WALL","WINDOW","VIRTUAL_WALL" -> Layer.SKY
        "UNKNOWN" -> if(p.y>eye.y+.48f || abs(ny)<.38f && (p-eye).length()>2.6f) Layer.SKY else Layer.LAND
        else -> Layer.LAND
    }
    // Remove only the wall patch seen through the canopy. Half-space clipping
    // inserts points ON the original triangle, never translating a room vertex.
    private val co=cos(yawRad)
    private val si=sin(yawRad)
    private fun relative(p:V):V {
        val d=p-pulse
        return V(co*d.x-si*d.z+WakeSequence.X,d.y,si*d.x+co*d.z+WakeSequence.Z)
    }
    private val view=relative(eye)
    private fun edge(p:V,i:Int):Float {
        val v=relative(p)
        val t=(view.z-v.z)/(view.z+CabinFit.FRONT).coerceAtLeast(.32f)
        return when(i){
            0 -> view.z-v.z-.06f
            1 -> v.x-view.x+(CabinFit.GLASS*frameX+view.x)*t
            2 -> view.x-v.x+(CabinFit.GLASS*frameX-view.x)*t
            3 -> v.y-view.y+(view.y-(.8f-.769f*frameY))*t
            else -> view.y-v.y+(.8f+.769f*frameY-view.y)*t
        }
    }
    private fun splitWall(a:V,b:V,c:V,layer:Layer) {
        var inside=listOf(a,b,c)
        for(i in 0..4){
            val outside=ArrayList<V>(6)
            val next=ArrayList<V>(6)
            var start=inside.last()
            var d=edge(start,i)
            for(p in inside){
                val e=edge(p,i)
                if((d<0)!=(e<0)){
                    val q=start+(p-start)*(d/(d-e))
                    outside.add(q);next.add(q)
                }
                if(e<0f)outside.add(p) else next.add(p)
                d=e;start=p
            }
            for(j in 2 until outside.size)triangle(outside[0],outside[j-1],outside[j],layer,0)
            if(next.size<3)return
            inside=next
        }
    }
    private fun region(p:V,n:V):Layer {
        val dx=abs(co*n.x-si*n.z);val dz=abs(si*n.x+co*n.z)
        val q=relative(p);val v=relative(eye)
        if(dx>dz)return if(q.x>v.x)Layer.STARBOARD else Layer.PORT
        return if(q.z>v.z)Layer.AFT else Layer.WALL
    }
    // A single continuous chart for each real surface, even across mesh anchors.
    // Preserve scale on small fragments. Fit larger planes once, never tile them.
    fun fitHull() {
        if(!furniture)return
        for(layer in listOf(Layer.STARBOARD,Layer.PORT,Layer.AFT,Layer.VAULT,Layer.WALL)){
            val groups=slices.filterKeys{it.layer==layer}.values
            if(groups.isEmpty())continue
            var lo=0f;var hi=1f;var low=0f;var high=1f
            for(g in groups)for(p in g){
                lo=min(lo,p.u);hi=max(hi,p.u);low=min(low,p.v);high=max(high,p.v)
            }
            for(g in groups)for(i in g.indices){
                val p=g[i]
                g[i]=p.copy(u=.002f+.996f*(p.u-lo)/(hi-lo),v=.002f+.996f*(p.v-low)/(high-low))
            }
        }
    }
    private fun uv(p:V,material:Layer,normal:V):Mapped {
        val d=p-eye
        if(furniture) {
            // Use the measured contour. Fabric coordinates stay fixed when the eye moves.
            val q=relative(p)
            val y=.5f+(.50f-q.y)/2.46f
            val fore=(q.z-.454f)/4.66f
            when(material){
                Layer.VAULT->return Mapped(p,.5f+q.x/4.66f,.5f-fore)
                Layer.STARBOARD->return Mapped(p,.5f+fore,y)
                Layer.PORT->return Mapped(p,.5f-fore,y)
                Layer.AFT->return Mapped(p,.5f-q.x/4.66f,y)
                Layer.WALL->return Mapped(p,.5f+q.x/4.66f,y)
                else->Unit
            }
            val nx=abs(co*normal.x-si*normal.z)
            val nz=abs(si*normal.x+co*normal.z)
            val top=abs(normal.y)>max(nx,nz)
            val across=if(top||nz>=nx)q.x else q.z
            val down=if(top)q.z else -q.y
            val size=when(material){
                Layer.LAND->.68f
                Layer.DECK->1.12f
                Layer.CASEWORK->.54f
                Layer.FLOOR->.64f
                else->.84f
            }
            return Mapped(p,across/size+.5f,down/size+.5f)
        }
        if(material==Layer.DECK) {
            val x=cos(yawRad)*d.x-sin(yawRad)*d.z
            val z=sin(yawRad)*d.x+cos(yawRad)*d.z
            return Mapped(p,.5f+x/3.4f,.5f+z/3.4f)
        }
        val u=.5f+(atan2(d.x,-d.z)+yawRad)/(2*PI.toFloat())
        val v=.5f+atan2(d.y,hypot(d.x,d.z))/PI.toFloat()
        return Mapped(p,u-floor(u),v)
    }
    fun face(a:V,b:V,c:V,tag:String) {
        if(full)return
        val p=(a+b+c)*(1f/3f)
        val d=(p-eye).length()
        if(!d.isFinite() || d !in .36f..12f)return
        val u=b-a
        val v=c-a
        val normal=V(u.y*v.z-u.z*v.y,u.z*v.x-u.x*v.z,u.x*v.y-u.y*v.x)
        val area=normal.length()
        if(!area.isFinite() || area<.00002f || tag=="UNKNOWN" && area<.0006f)return
        val material=layer(tag,p,normal.y/area)?:return
        if(material==Layer.WALL) {
            val side=region(p,normal)
            if(side==Layer.WALL)splitWall(a,b,c,material) else triangle(a,b,c,side,0)
        } else triangle(a,b,c,material,0)
    }
    private fun triangle(a:V,b:V,c:V,material:Layer,depth:Int) {
        if(full)return
        // Long narrow triangles from the scanner should not use the
        // same budget as a broad wall. Bisect only the longest edge.
        if(depth<7){
            val ab=(a-b).length()
            val bc=(b-c).length()
            val ca=(c-a).length()
            val cut=if(material==Layer.LAND) .88f else .66f
            if(maxOf(ab,bc,ca)>cut) {
                val (x,y,z)=when {
                    ab>=bc && ab>=ca -> Triple(a,b,c)
                    bc>=ca -> Triple(b,c,a)
                    else -> Triple(c,a,b)
                }
                val h=(x+y)*.5f
                triangle(x,h,z,material,depth+1)
                triangle(h,y,z,material,depth+1)
                return
            }
        }
        val center=(a+b+c)*(1f/3f)
        val band=(((center-pulse).length()-.2f)/step).toInt().coerceIn(0,15)
        val u=b-a;val v=c-a
        val n=V(u.y*v.z-u.z*v.y,u.z*v.x-u.x*v.z,u.x*v.y-u.y*v.x)
        if(n.length()<.0000001f)return
        val out=slices.getOrPut(Patch(band,material)){arrayListOf()}
        val x=uv(a,material,n)
        val y=uv(b,material,n)
        val z=uv(c,material,n)
        val seam=!furniture && material!=Layer.DECK && maxOf(x.u,y.u,z.u)-minOf(x.u,y.u,z.u)>.5f
        fun add(p:Mapped) {out.add(if(seam && p.u<.5f)p.copy(u=p.u+1f) else p)}
        add(x);add(y);add(z)
        triangles++
    }
}

internal class RoomWave {
    var amount=0f
        private set
    fun advance(dt:Float,outward:Boolean):Float {
        val step=dt.coerceIn(0f,.16f)/2.85f
        amount=(amount+if(outward) step else -step).coerceIn(0f,1f)
        return amount
    }
    fun coverage(band:Int,last:Int):Float {
        val a=((last+3f)*amount-band).coerceIn(0f,3f)/3f
        return a*a*(3f-2f*a)
    }
    fun reset(){amount=0f}
}

