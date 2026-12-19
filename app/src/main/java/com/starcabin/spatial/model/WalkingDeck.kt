package com.starcabin.spatial.model

import kotlin.math.*

/** Tracking stays in the physical room. This class only moves the local deck
 * and the parked ship by an equal amount under the player. */
internal class WalkingDeck{
    var ice=false;private set
    private var court:DreamGarden?=null
    val location get()=point
    private var head:V?=null
    private var roomShift=V()
    private var height=.917f
    private var parked=V()
    private var hatch=V()
    private var point=V()
    private var goal:V?=null
    private var visiting=false
    private var grip:V?=null
    private var blend=0f
    private var trek:Trek?=null
    val frame get()=trek?.frame
    val elevation get()=trek?.alt?:0.0
    val ascent get()=trek?.ascent?:0.0
    val distance get()=trek?.distance?:((point-hatch).length().toDouble())
    fun boarding(a:Approach,ruins:DreamGarden?=null){
        court=if(a.site.ruin)requireNotNull(ruins) else null
        ice=a.site.ice;trek=if(ice)Trek(a) else null;parked=V(a.p.x.toFloat(),0f,a.p.z.toFloat())
        height=a.p.y.toFloat()
        hatch=parked+V(if(ice)2.36f else if(court!=null)-3.45f else -2.36f,0f,.31f)
        point=hatch;head=null;roomShift=V();blend=0f;goal=null;visiting=false;grip=null
    }
    // Calibrate seated/standing once. Subsequent real steps are not amplified.
    fun room(eye:V,desk:V){
        if(court==null)return
        val previous=head
        val relative=eye-desk
        if(previous==null){
            roomShift=V(relative.x,eye.y-1.69f,relative.z)
        }else{
            val delta=V(relative.x-previous.x,0f,relative.z-previous.z)
            if(delta.length()<.32f)move(delta)
            roomShift+=delta
        }
        head=relative
    }
    fun atHatch()=distance<1.68
    fun home(){if(court!=null)return;visiting=false;goal=hatch}
    fun toggleDestination():Boolean{
        if(court!=null)return false
        if(ice&&(hypot(parked.x,parked.z)>45f||height< -1000)){home();return false}
        visiting=!visiting
        goal=if(!visiting)hatch else if(ice)V(5.47f,0f,-.71f) else V(-7.05f,0f,2.52f)
        return visiting
    }
    fun cross(t:Float,outbound:Boolean){
        val u=t.coerceIn(0f,1f)
        blend=if(outbound)u*u*(3-2*u) else 1-u*u*(3-2*u)
        goal=null;grip=null
    }
    fun offset(deskY:Float):V{
        val delta=trek?.let{t->
            val p=t.offset()
            V(p.x.toFloat(),p.y.toFloat(),p.z.toFloat())
        }?: (point-parked-V(0f,height,0f))
        val curve=sin(PI.toFloat()*blend)
        return V(delta.x*blend+(if(ice).26f else -.26f)*curve,(deskY+delta.y+.10f)*blend+.19f*curve,delta.z*blend-.67f*curve)-roomShift*blend
    }
    fun authored()=trek?.let{t->
        val p=t.frame.n.point(t.alt)
        V(p.x.toFloat()-3.8f,p.y.toFloat(),p.z.toFloat()-2.2f)
    }?:V(-point.x-3.4f,0f,-point.z)
    private fun blocked(x:Float,z:Float):Boolean{
        val dz=z-parked.z
        court?.let{
            if(hypot(x-parked.x,dz-dz.coerceIn(-1.65f,5.15f))<2.89f)return true
            return !it.inside(x,z)
        }
        if(hypot(x-parked.x,dz-dz.coerceIn(-.63f,4.99f))<1.71f)return true
        return x !in -12.1f..7f||z !in -7.1f..13.35f||
            abs((x+7.8f+z-3.2f)*.7071f)<1.38f&&abs((x+7.8f-z+3.2f)*.7071f)<.677f||
            (x< -10f&&z>9.45f)
    }
    fun stopDrag(){grip=null;goal=null}
    fun walk(dt:Float,hand:V?,pinch:Float){
        val step=dt.coerceIn(0f,.10f)*1.55f
        val previous=grip
        grip=if(pinch>.68f)hand else null
        if(grip!=null)goal=null
        // A held left pinch is a spring-centred translation control in the ruins.
        // Releasing stops, and a new pinch establishes a fresh neutral point.
        if(court!=null&&previous!=null&&grip!=null)grip=previous
        val input=when{
            grip!=null&&previous!=null->if(court==null)(previous-requireNotNull(grip))*3.8f else {
                val d=previous-requireNotNull(hand)
                val r=hypot(d.x,d.z)
                d*(step*1.44f*((r-.026f)/.15f).coerceIn(0f,1f)/r.coerceAtLeast(.001f))
            }
            goal!=null&&trek!=null->{
                val t=requireNotNull(trek)
                val at=if(visiting) (POLE*RADIUS+SpacePoint(5.47,0.0,-.71)).unit() else t.hatch
                val bearing=t.frame.local(at)*RADIUS
                V(bearing.x.toFloat(),0f,bearing.z.toFloat())
            }
            goal!=null->requireNotNull(goal)-point
            else->return
        }
        val delta=V(input.x,0f,input.z)
        val d=delta.length()
        if(d<.001f){goal=null;return}
        val advance=delta*(step/d).coerceAtMost(1f)
        trek?.let{
            it.step(advance.x.toDouble(),advance.z.toDouble(),pinch>.84f||goal!=null)
            return
        }
        move(advance)
    }
    private fun move(advance:V){
        val next=point+advance
        if(!blocked(next.x,point.z))point=V(next.x,0f,point.z)
        if(!blocked(point.x,next.z))point=V(point.x,0f,next.z)
    }
}

/** A second local frame for the walk. The parked ship retains its inertial pose. */
internal class Trek(private val ship:Approach){
    var frame=ship.frame.move(2.36,.31);private set
    val hatch=frame.n
    var alt=hatch.ground();private set
    var ascent=0.0;private set
    var grade=0.0;private set
    val distance get()=frame.n.arc(hatch)
    fun offset()=frame.local(frame.n.point(alt)-ship.p)
    fun step(x:Double,z:Double,assist:Boolean){
        val d=hypot(x,z)
        if(d<1e-7)return
        val slope=(frame.move(x,z).n.ground()-alt)/d
        grade=Math.toDegrees(atan(slope))
        if(abs(slope)>.84&&!assist)return
        val k=1/sqrt(1+slope*slope)/(1+max(0.0,slope)*.55)
        val next=frame.move(x*k,z*k)
        val h=next.n.ground();val p=next.n.point(h)
        val local=ship.frame.local(p-ship.p)
        if(abs(local.y)<6&&hypot(local.x,local.z-local.z.coerceIn(-.63,4.99))<1.71)return
        val a=p.x;val c=p.z
        if(p.y> -RADIUS&&hypot(a,c)<45&&!(c>=9&&a>1.3&&a<6.3)){
            if(a< -5.8||a>13.8||c>11||c< -5.1||a>5.88&&a<9.50&&c< -1.60||
                a>6.35&&a<8.42&&c<.7||hypot(a-6.25,c+.94)<.35)return
        }
        ascent+=max(0.0,h-alt)
        alt=h;frame=next
    }
}
