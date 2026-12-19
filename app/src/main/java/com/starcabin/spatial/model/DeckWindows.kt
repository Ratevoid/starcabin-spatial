package com.starcabin.spatial.model

import kotlin.math.*

/** All window positions are metres in desk space. HMD changes never move a parked card. */
internal class DeckWindows {
    var home=V(0f,.5f,.55f)
    val places=Array(3){V()}
    val scales=FloatArray(3){1f}
    var active=-1
    var slot=-1
    private var start=V()
    private var from=V()
    private var gain=1f
    private val ready=BooleanArray(2)
    var chartScale=1f
    var chartYaw=0f
    private var baseline=0f
    private var angle=0f
    private var initial=1f
    private var initialYaw=0f
    var zooming=false
    val occupied get()=active>=0||zooming
    fun arrange(eye:V){
        home=eye
        for(i in places.indices){
            places[i]=eye+V((i-1)*.50f,if(i==1)-.17f else -.08f,if(i==1)-.54f else -.79f)
            scales[i]=1f
        }
        release()
    }
    fun release(){active=-1;slot=-1;zooming=false;baseline=0f;ready.fill(false)}
    fun clearLane(){
        places.indices.forEach { i->
            val p=places[i]-home
            if(abs(p.x)<.16f+.33f*abs(p.z))park(i)
        }
    }
    fun park(i:Int){
        val p=places[i]-home
        val side=if(p.x<-.025f || abs(p.x)<=.025f && i==0)-1f else 1f
        val z=p.z.coerceIn(-.93f,-.32f)
        val x=max(abs(p.x),.18f*scales[i]+.34f*abs(z))
        places[i]=home+V(side*x,p.y,z)
        for(j in places.indices)if(j!=i){
            val delta=places[i]-places[j]
            if(abs(delta.x)<.29f&&abs(delta.y)<.19f&&abs(delta.z)<.18f)
                places[i]=places[i].copy(y=places[j].y+.224f)
        }
    }
    fun step(tips:List<V?>,amount:FloatArray,shown:Boolean,chart:Boolean,drive:Boolean,mask:Int=7){
        if(drive){release();return}
        for(i in 0..1)if(amount[i]<.36f)ready[i]=true
        if(active>=0){
            val p=tips[active]
            if(!shown||chart||p==null||!p.length().isFinite()||amount[active]<.36f||!amount[active].isFinite()){
                release();return
            }
            val q=from+(p-start)*gain-home
            places[slot]=home+V(q.x.coerceIn(-.93f,.93f),q.y.coerceIn(-.31f,.33f),q.z.coerceIn(-1.2f,-.32f))
            return
        }
        val a=tips[0];val b=tips[1]
        if(chart && a!=null&&b!=null&&a.length().isFinite()&&b.length().isFinite()&&amount.all{it>if(zooming).36f else .72f}){
            val d=b-a
            val bearing=atan2(d.z,d.x)
            if(!zooming){
                if(d.length()<.10f)return
                zooming=true;baseline=d.length();initial=chartScale;angle=bearing;initialYaw=chartYaw
            }
            chartScale=(initial*d.length()/baseline).coerceIn(.55f,1.55f)
            chartYaw=initialYaw+(bearing-angle)*57.29578f
            return
        }
        zooming=false
        if(!chart){chartScale=1f;chartYaw=0f}
        if(!shown||chart)return
        for(i in 0..1){
            val p=tips[i]?:continue
            if(!ready[i]||!amount[i].isFinite()||amount[i]<.72f)continue
            ready[i]=false
            val ray=p-home
            if(!ray.length().isFinite()||ray.z>-.10f)continue
            for(j in places.indices){
                if((mask and (1 shl j))==0)continue
                val c=places[j]
                val yaw=atan2(home.x-c.x,home.z-c.z)
                val nx=sin(yaw);val nz=cos(yaw)
                val den=ray.x*nx+ray.z*nz
                if(den>=-.05f)continue
                val k=((c.x-home.x)*nx+(c.z-home.z)*nz)/den
                val q=home+ray*k-c
                if(k in .65f..3.4f && abs(q.x*nz-q.z*nx)<.132f && abs(q.y+.078f)<.039f){
                    active=i;slot=j;from=c;start=p;gain=k.coerceIn(1f,2.2f);return
                }
            }
        }
    }
}
