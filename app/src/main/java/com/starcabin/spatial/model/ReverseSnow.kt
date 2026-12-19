package com.starcabin.spatial.model

import kotlin.math.*

/** Points in this simulation are local metres except for persistent roots
 * and flying seeds, whose positions are doubles relative to Europa's centre. */
internal class ReverseSnow(saved:String=""){
    companion object {
        const val LIMIT=18
        const val FLAKES=32
    }
    data class Flower(val root:SpacePoint,val stretch:Float,val tilt:Float,val turn:Float){
        val height get()=.82f+.56f*stretch
        var growth=1f
        var delay=Float.POSITIVE_INFINITY
        var pulse=0f
        var touching=false
        var local=V()
        val heart get()=local+V(0f,height*growth,0f)
        val width get()=.58f+.45f*stretch+.48f*pulse
    }
    private var frame=Frame(POLE)
    private var foot=POLE*RADIUS
    private fun local(p:SpacePoint)=frame.local(p-foot).let{V(it.x.toFloat(),it.y.toFloat(),it.z.toFloat())}
    private fun basis(v:V)=frame.body(SpacePoint(v.x.toDouble(),v.y.toDouble(),v.z.toDouble()))
    private fun world(p:V)=foot+basis(p)
    private val roots=ArrayList<Flower>()
    val flowers:List<Flower> get()=roots
    var revision=0;private set
    private var started=false
    private var time=0f
    private var stamp=-1L
    private var armed=false
    private var leftReady=false
    private var inhibitWalk=false
    var held=false;private set
    var pulling=false;private set
    val allowWalk get()=!held&&!inhibitWalk
    var stretch=0f;private set
    var tilt=0f;private set
    private var velocity=V()
    private var previous:V?=null
    private var launch:SpacePoint?=null
    private var drift=SpacePoint()
    private var age=0f
    val flying get()=launch!=null
    val flakes=Array(FLAKES){V()}
    private val base=Array(FLAKES){SpacePoint()}
    private val heights=FloatArray(FLAKES)
    private var respawns=0
    private var ship=V(500f)
    private var approach=0f
    private var linger=0f
    val face get()=if(pulling)tilt*55f else 0f

    init{
        for(line in saved.lines().takeLast(LIMIT)){
            val d=line.split(',').map{it.toDoubleOrNull()?:Double.NaN}
            if(d.size!=6||d.any{!it.isFinite()})continue
            val p=SpacePoint(d[0],d[1],d[2])
            if(abs(p.length()-RADIUS)>24000||d[3] !in 0.0..1.0||abs(d[4])>1.0||abs(d[5])>360.0)continue
            val n=p.unit()
            val h=n.ground()
            val point=if(abs(p.length()-RADIUS-h)<.0001)p else n*(RADIUS+h)
            roots.add(Flower(point,d[3].toFloat(),d[4].toFloat(),d[5].toFloat()))
        }
    }
    fun save()=roots.joinToString("\n"){with(it){"${root.x},${root.y},${root.z},$stretch,$tilt,$turn"}}
    private var transplant:Flower?=null
    fun lifted(f:Flower)=transplant===f&&(held||flying)
    private fun resetGrab(){
        if(!flying)transplant=null
        held=false;pulling=false;armed=false;leftReady=false
        velocity=V();previous=null;stamp=-1L
    }
    fun leave(){
        launch=null;resetGrab();started=false;inhibitWalk=false;linger=0f;approach=0f
        for(f in roots){f.touching=false;f.pulse=0f;f.delay=Float.POSITIVE_INFINITY;f.growth=1f}
    }
    private fun plant(p:SpacePoint){
        val n=p.unit()
        val point=n*(RADIUS+n.ground())
        val q=local(point)-ship
        if(abs(q.y)<4f&&hypot(q.x,q.z-q.z.coerceIn(-.63f,4.99f))<1.73f)return
        val neighbor=roots.firstOrNull{it!==transplant&&(it.root-point).length()<.34}
        if(neighbor!=null){wave(neighbor);return}
        transplant?.let{roots.remove(it)}
        transplant=null
        if(roots.size==LIMIT)roots.removeAt(0)
        roots.add(Flower(point,stretch,tilt,(time*39f)%360f).apply{
            growth=0f;local=local(point)
        })
        revision++
    }
    private fun wave(origin:Flower){
        for(f in roots){
            val r=(f.root-origin.root).length()
            if(r<9)f.delay=min(f.delay,r.toFloat()/3.5f)
        }
    }
    fun viewFrom(frame:Frame,altitude:Double) {
        this.frame=frame
        foot=frame.n*(RADIUS+altitude)
        for(f in roots)f.local=local(f.root)
    }
    private fun launchStep(dt:Float){
        var p=launch?:return
        val steps=ceil(dt/.016f).toInt().coerceAtLeast(1)
        val step=dt.toDouble()/steps
        age+=dt
        repeat(steps){
            val a=p.unit()*(-1.315)
            val next=p+drift*step+a*(.5*step*step)
            drift+=a*step
            val gap=local(next)-ship
            if(abs(gap.y)<3.8f&&hypot(gap.x,gap.z-gap.z.coerceIn(-.63f,4.99f))<1.73f){
                launch=null;flakes[0]=local(p);return
            }
            if(next.length()-RADIUS<=next.unit().ground()+.017){
                var lo=p;var hi=next
                repeat(7){
                    val q=(lo+hi)*.5
                    if(q.length()-RADIUS>q.unit().ground()+.017)lo=q else hi=q
                }
                plant(hi)
                launch=null
                flakes[0]=local(hi)
                return
            }
            p=next
        }
        launch=if(age<9f)p else null
        flakes[0]=local(p)
    }
    private fun spawn(i:Int,initial:Boolean){
        val a=i*2.39996f+respawns++*.011f
        val r=.68f+((i*13+respawns)%31)*.136f
        val n=frame.offset((r*cos(a)).toDouble(),(r*sin(a)).toDouble())
        base[i]=n*(RADIUS+n.ground())
        heights[i]=if(initial)(i*.791f)%3.1f else 0f
    }
    private fun receive(t:Long,left:CourtHand?,right:CourtHand?){
        if(left?.open==true){inhibitWalk=false;leftReady=true}
        if(left==null){leftReady=false;pulling=false}
        if(t<0||right==null){
            if(held)inhibitWalk=true
            resetGrab()
            return
        }
        if(t==stamp)return
        val delta=t-stamp
        if(stamp>=0&&delta !in 1L..90L){
            if(held)inhibitWalk=true
            resetGrab()
        }
        stamp=t
        if(right.open)armed=true
        if(flying)return
        if(held){
            val center=right.center
            val old=previous
            if(old!=null&&(old-center).length()>.26f){
                resetGrab();inhibitWalk=true;return
            }
            if(right.open){
                launch=world(flakes[0]);age=0f
                drift=basis(velocity.cap(3.35f))
                held=false;pulling=false;previous=null
                return
            }
            if(old!=null)velocity=velocity*.56f+((center-old)*(1000f/delta.coerceAtLeast(5))).cap(4f)*.44f
            previous=center
            if(left?.shut==true&&leftReady){
                leftReady=false
                if((left.center-center).length()<.162f)pulling=true
            }
            if(left?.open==true)pulling=false
            if(pulling&&left!=null){
                val v=left.center-center
                stretch=((v.length()-.10f)/.48f).coerceIn(0f,1f)
                tilt=(v.y/.32f).coerceIn(-1f,1f)
                flakes[0]=(left.center+center)*.5f
            }else flakes[0]=center
            return
        }
        if(!right.shut||!armed)return
        armed=false
        val p=right.center
        val picked=roots.firstOrNull{it.growth>.92f&&(p-it.heart).length()<.15f}
        if(picked==null&&flakes.none{(it-p).length()<.076f})return
        transplant=picked
        stretch=picked?.stretch?:0f
        tilt=picked?.tilt?:0f
        held=true;inhibitWalk=true
        flakes[0]=p;previous=p;velocity=V()
    }
    fun tick(dt:Float,stamp:Long,frame:Frame,alt:Double,eye:V,ship:V,left:CourtHand?,right:CourtHand?){
        val h=dt.coerceIn(0f,.1f)
        viewFrom(frame,alt);this.ship=ship
        time+=h
        val l=left?.takeIf{it.valid}
        val r=right?.takeIf{it.valid}
        if(!started){
            flakes[0]=eye+V(.24f,-.34f,-.56f)
            for(i in 1 until FLAKES)spawn(i,true)
            started=true
        }
        for(i in 1 until FLAKES){
            heights[i]+=h*(.18f+.067f*(i%5))
            val p=local(base[i])
            if(heights[i]>3.6f||p.length()>7f){spawn(i,false)}
            val a=i*2.7f+time*1.4f
            val q=local(base[i])+V(.094f*sin(a),heights[i],.11f*cos(a))
            val away=q-eye
            flakes[i]=if(away.length()<.27f)eye+away*(.27f/away.length().coerceAtLeast(.001f)) else q
        }
        if(!held&&!flying){
            val idle=eye+V(.22f+.13f*sin(time),-.34f+.12f*sin(time*1.8f),-.62f)
            val palm=r?.takeIf{it.open&&(it.index-eye).length()>.195f}?.index
            // Don't fly back toward idle in the very frame the index meets the
            // thumb. Keep a perched crystal within reach through the closing arc.
            if(palm!=null)linger=.18f else linger=max(0f,linger-h)
            val target=when{
                palm!=null->palm+V(0f,.022f)
                r!=null&&linger>0f&&(flakes[0]-r.index).length()<.12f->flakes[0]
                else->idle
            }
            val delta=target-flakes[0]
            if(h>0f)flakes[0]+=delta.cap(h*1.53f)
            approach+=(if(palm!=null)1f-approach else -approach)*(1-exp(-h*5f))
        }
        receive(stamp,l,r)
        launchStep(h)
        for(f in roots){
            f.growth=min(1f,f.growth+h*.72f)
            fun touching(hand:CourtHand?)=hand!=null&&hand.open&&(hand.index-f.heart).length()<.24f
            val touch=f.growth>.92f&&!held&&(touching(l)||touching(r))
            if(touch&&!f.touching)wave(f)
            f.touching=touch
        }
        for(f in roots){
            f.delay-=h
            if(f.delay<=0f){f.delay=Float.POSITIVE_INFINITY;f.pulse=1f}
            f.pulse=max(0f,f.pulse-h*.78f)
        }
    }
    val size get()=if(held)1f+stretch*4f else if(flying)1f+stretch else .8f+.2f*approach
}
