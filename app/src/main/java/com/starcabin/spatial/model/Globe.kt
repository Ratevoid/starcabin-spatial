package com.starcabin.spatial.model

import kotlin.math.*

/** Body-fixed coordinates in metres. The camp lies on the positive Y radius.
 * Shared terrain definition with desktop-preview/terrain.mjs, including Int overflow. */
internal const val RADIUS=940004.0
internal val POLE=SpacePoint(y=1.0)
internal fun SpacePoint.unit()=this*(1/max(1e-14,length()))
internal fun SpacePoint.cross(b:SpacePoint)=SpacePoint(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x)
internal fun SpacePoint.ground()=Globe.height(x,y,z)
internal fun SpacePoint.point(alt:Double)=this*(RADIUS+alt)-POLE*RADIUS
internal fun SpacePoint.arc(b:SpacePoint)=RADIUS*atan2(cross(b).length(),dot(b))
internal fun SpacePoint.tangent():SpacePoint{
    val seed=if(abs(x)>.94)SpacePoint(z=1.0) else SpacePoint(1.0)
    return (seed-this*dot(seed)).unit()
}
internal data class Frame(val n:SpacePoint,val e:SpacePoint=n.tangent()){
    val b=e.cross(n)
    fun local(p:SpacePoint)=SpacePoint(p.dot(e),p.dot(n),p.dot(b))
    fun body(p:SpacePoint)=e*p.x+n*p.y+b*p.z
    fun offset(x:Double,z:Double)=(n+e*(x/RADIUS)+b*(z/RADIUS)).unit()
    fun move(x:Double,z:Double,r:Double=RADIUS):Frame{
        val len=hypot(x,z)
        if(len<1e-12)return this
        val s=sin(len/r);val c=cos(len/r)
        val t=e*(x/len)+b*(z/len)
        return Frame((n*c+t*s).unit(),(e-n*(s*x/len)+t*((c-1)*x/len)).unit())
    }
    fun attitude(pitch:Double=0.0):SpacePoint{
        val camp=Site.camp
        val east=camp.rotate(e);val up=camp.rotate(n);val aft=camp.rotate(b)
        val s=sin(Math.toRadians(pitch));val c=cos(Math.toRadians(pitch));val z=aft*c-up*s
        return SpacePoint(-Math.toDegrees(atan2(z.x,z.z)),Math.toDegrees(asin((-z.y).coerceIn(-1.0,1.0))),
            -Math.toDegrees(atan2(east.y,up.y*c+aft.y*s)))
    }
}
internal data class Footprint(val top:Double,val angle:Double,val site:Boolean,val safe:Boolean)
internal object Globe{
    private fun hash(i:Int):Double{
        var k=(i xor (i ushr 16))*0x7feb352d
        k=(k xor (k ushr 15))*0x846ca68b.toInt()
        return (k xor (k ushr 16))/2147483648.0
    }
    private fun s(v:Double)=v.coerceIn(0.0,1.0).let{it*it*(3-2*it)}
    private fun sq(v:Double)=v*v
    fun noise(a:Double,b:Double,c:Double,scale:Double):Double{
        val i=floor(a/scale).toInt();val j=floor(b/scale).toInt();val k=floor(c/scale).toInt()
        val x=s(a/scale-i);val y=s(b/scale-j);val z=s(c/scale-k)
        val q=i*1619+j*31337+k*6971+73211
        val p0=hash(q)*(1-x)+hash(q+1619)*x
        val p1=hash(q+31337)*(1-x)+hash(q+32956)*x
        val p2=hash(q+6971)*(1-x)+hash(q+8590)*x
        val p3=hash(q+38308)*(1-x)+hash(q+39927)*x
        return (p0*(1-y)+p1*y)*(1-z)+(p2*(1-y)+p3*y)*z
    }
    fun height(u:Double,v:Double,w:Double):Double{
        val x=u*RADIUS;val y=v*RADIUS;val z=w*RADIUS;val r2=x*x+z*z
        if(y>0&&r2<48400){
            val r=sqrt(r2)
            if(r<46)return -.5*r2/RADIUS-.15*s((r-21)/20)
            return -.15+s((r-62)/130)*(2.2*sin(x*.038)*sin(z*.047)+1.3*sin(.071*x+.032*z))
        }
        val a=noise(x+18700,y-39000,z,171000.0)
        val b=noise(x+18000*a,y,z-33000*a,53300.0)
        val f=noise(x,y+3800*b,z-7400*b,14800.0)
        val rift=abs(b+.16*f)
        val tectonic=s((a+.44)*1.4+.65*b)
        val range=3970*a+2910*b+1160*f+tectonic*(6200*sq(max(0.0,1-2.55*rift))-1460)
        val rim=abs(f+.29*noise(x,z,y,4000.0))
        val folds=1080*sq(max(0.0,1-2.6*rim))+730*noise(x,z,y,2620.0)
        val l=noise(x,y,z,635.0);val field=noise(z,y,x,175.0)
        val micro=s((l+.31)*1.7)*(12.5*noise(x,z,y,57.0)+3.2*noise(y,x,z,13.7))+
            .45*noise(x,y,z,4.6)+.075*noise(z,x,y,1.32)
        val raw=range+folds+220*l+49*field
        val strata=raw/150;val lo=floor(strata);val t=strata-lo
        val cap=s((.30-l-.16*field)*2.3)
        val shelf=(lo+.5+.5*(s((t-.83)/.17)-s((.17-t)/.17)))*150
        val relief=raw*(1-cap)+shelf*cap+micro*(1-.93*cap)+cap*(.12*noise(x,z,y,6.0)+1.3*noise(x,z,y,90.0))
        if(y>0&&r2<361000000){
            val r=sqrt(r2);val edge=s((r-220)/90)
            val plain=-.15+2.2*sin(x*.038)*sin(z*.047)+1.3*sin(.071*x+.032*z)
            return plain*(1-edge)+edge*(relief*s((r-220)/18780)+
                (1-s((r-1800)/10000))*(157*noise(x,y,z,740.0)+27*field+micro)*s((r-220)/690))
        }
        if(y<0&&r2<6400000000.0){
            val r=sqrt(r2);val k=s((r-12200)/67800)
            val peak=max(0.0,1-hypot(x*.88+z*.21,z-10200)/9400)
            val summit=max(0.0,1-hypot(x*.89,z-122)/108)
            val ice=4.6*noise(x,y,z,90.0)+.72*noise(x,z,y,13.0)+.19*noise(z,x,y,3.2)
            val gullies=abs(noise(x+440*l,y,z,1450.0))+.42*abs(noise(z,x,y,314.0))+.15*abs(l)
            val moraine=s((r-18)/56)*(1-s((r-120)/80))*(1.4*noise(x,z,y,9.0)+3.8*noise(z,y,x,30.0)+.33*noise(x,y,z,2.4))
            val crown=moraine+peak.pow(1.65)*(6850-1760*gullies+640*l+152*field+micro)+
                s((r-240)/1080)*(290*noise(x,y,z,1630.0)+47*field+micro+105*s((r-1400)/5000))
            return k*relief+(1-k)*(1120+crown+s((r-12)/48)*(ice+52*s(summit))+.04*noise(x,y,z,3.0))
        }
        return relief
    }
    /** Closest crossing of the physical ice, independent of display depth compression. */
    fun trace(origin:SpacePoint,direction:SpacePoint):SpacePoint?{
        if(direction.length()<1e-8)return null
        val d=direction.unit()
        val mid=-origin.dot(d)
        val disc=mid*mid-origin.dot(origin)+sq(RADIUS+24000)
        if(disc<0||mid<=0)return null
        var t=max(0.0,mid-sqrt(disc))
        var last=t
        val end=mid+sqrt(disc)
        repeat(500){
            if(t>end)return null
            val q=origin+d*t
            val gap=q.length()-RADIUS-q.unit().ground()
            if(gap<=.003){
                repeat(20){
                    val u=(last+t)*.5
                    val p=origin+d*u
                    if(p.length()-RADIUS>p.unit().ground())last=u else t=u
                }
                return (origin+d*t).unit()
            }
            last=t
            t+=max(.01,gap*.25)
        }
        return null
    }
    private val gear=doubleArrayOf(-1.15,-1.0,1.15,-1.0,-1.15,2.0,1.15,2.0,-1.15,5.4,1.15,5.4,0.0,3.0,2.36,.31)
    fun check(f:Frame):Footprint{
        val h=f.n.ground()
        var lo=Double.POSITIVE_INFINITY;var hi=-lo;var slope=0.0
        for(i in gear.indices step 2){
            val x=gear[i];val z=gear[i+1]
            val level=f.offset(x,z).ground()
            lo=min(lo,level);hi=max(hi,level);slope=max(slope,abs(level-h)/hypot(x,z))
        }
        val angle=Math.toDegrees(atan(max(slope,(hi-lo)/6.4)))
        val r=hypot(f.n.x,f.n.z)*RADIUS
        val site=f.n.y>0&&r>=2.2&&r<49
        return Footprint(max(hi,h),angle,site,!site&&angle<=8&&hi-lo<.74)
    }
}
