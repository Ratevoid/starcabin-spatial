package com.starcabin.spatial.model

import kotlin.math.*

/** In metres in the court frame. Deliberately no cursor, gaze target or pose synthesis. */
internal data class CourtHand(val thumb:V,val index:V,val pinch:Float){
    val center get()=(thumb+index)*.5f
    val gap get()=(thumb-index).length()
    val valid get()=pinch.isFinite()&&gap.isFinite()&&gap<.24f
    val shut get()=gap<.033f&&(pinch>.64f||gap<.018f)
    val open get()=gap>.047f||pinch<.24f&&gap>.026f
}
internal class DreamGarden {
    companion object {
        val beds = listOf(V(-15f,1.32f,-14f), V(15f,1.32f,-14f))
        val seal = V(-15.48f,1.32f,0f)
        fun fruit(i:Int) = beds[i]+V(if(i==0).51f else -.51f,-.18f,.255f)
        private const val TAU=6.2831853f
    }
    val seeds=BooleanArray(2)
    val growth=FloatArray(2)
    var bridge=0f; private set
    var door=0f; private set
    var sun=0f; private set
    var archive=false; private set
    var bloom=false; private set
    var linked=false; private set
    private var unlocked=false
    private var here=V(-3.45f,0f,.31f)
    private var time=0f
    private var last=-1L
    private val armed=BooleanArray(2)
    private val tips=arrayOfNulls<V>(2)
    private val speed=Array(2){V()}
    var owner:Int?=null; private set
    private var walking=false
    val canWalk get()=walking&&owner==null
    private var perch:Int?=null
    private var flight=0f
    private var launch=V()
    private var scatter=0f
    private var gust=V()
    var guide=here+V(-.15f,1.42f,-.83f);private set
    val resting get()=perch!=null||owner!=null
    private val track=ArrayList<V>(128)
    private var memory=emptyList<V>()
    private var origin=V()
    private var extent=.1f
    var looping=false;private set
    val remembered get()=memory.isNotEmpty()
    private var phase=0f
    private var display=0f
    val wings=FloatArray(2)
    private var awake=0f
    private var spread=0f
    private var reach=0f
    private var scale=1f
    private val closeToQueen get()=abs(here.x)<5f && here.z< -30f
    private fun near(a:V,b:V)=hypot(a.x-b.x,a.z-b.z)

    fun inside(x:Float,z:Float):Boolean {
        if(beds.any{hypot(x-it.x,z-it.z)<.96f})return false
        if(abs(z-15.5f)<1.1f&&abs(x) in 10.64f..14.63f)return false
        if(abs(x)<15.65f&&z> -16.65f&&z<17.35f)return true
        val width=if(x> -16.55f)1.04f else 2.55f
        if(x<= -15.65f&&door>=1f&&x> -24.45f&&abs(z)<width)return hypot(x+21.6f,z)>1.16f
        if(z< -30.35f&&z> -41.65f&&abs(x)<8.5f)
            return (0..2).none{hypot(abs(x)-(if(it==1)6f else 4.8f),z+32+it*3.9f)<1.94f}
        return bridge>=1&&abs(x)<2.1f&&z in -30.35f..-16.65f
    }
    fun visit(p:V){
        here=p
        if(door==1f&&p.x< -19f&&inside(p.x,p.z))archive=true
        // The path grows towards a visitor. There is no required gesture or quota.
        if(abs(p.x)<4.7f&&p.z< -12.6f)linked=true
    }
    fun cancel(){
        last=-1;walking=false;armed.fill(false);tips.fill(null);speed.fill(V())
        owner=null;perch=null;track.clear()
    }
    private fun record(p:V){
        val prev=track.lastOrNull()
        if(prev!=null&&(prev-p).length()<.013f)return
        if(track.size>=192)track.removeAt(0)
        track.add(p)
    }
    // Resampling by distance makes a hesitant stroke fly smoothly. Closed
    // paths circulate, open ones reverse, never teleport across a gap.
    private fun release(v:V){
        flight=.8f
        launch=v.cap(2.5f)
        owner=null
        val arc=FloatArray(track.size)
        for(i in 1..track.lastIndex)arc[i]=arc[i-1]+(track[i]-track[i-1]).length()
        val length=arc.last()
        if(length>.115f){
            val middle=track.fold(V()){a,b->a+b}*(1f/track.size)
            val radius=track.maxOf{(it-middle).length()}
            if(radius>.052f){
                looping=length>.32f&&(track.first()-track.last()).length()<max(.068f,radius*.55f)
                val total=if(looping)length+(track.first()-track.last()).length() else length
                var j=1
                memory=List(81){i->
                    val d=total*i/80f
                    while(j<arc.lastIndex&&arc[j]<d)j++
                    if(d>length)track.last()+(track.first()-track.last())*((d-length)/(total-length))
                    else track[j-1]+(track[j]-track[j-1])*((d-arc[j-1])/(arc[j]-arc[j-1]))
                }
                extent=radius
                origin=middle
                phase=0f
                display=10f
                scale=1f
            }
        }
        track.clear()
    }
    fun path(u:Float):V{
        if(!remembered)return V()
        val a=u-floor(u)
        val x=(if(looping)a else 1f-abs(a*2f-1f))*80f
        val i=x.toInt().coerceIn(0,79)
        return memory[i]+(memory[i+1]-memory[i])*(x-i)
    }
    fun souvenir(t:Float)=(path(t*.26f)-origin)*(.073f/extent)+V(0f,.143f,0f)
    fun hands(stamp:Long,left:CourtHand?,right:CourtHand?){
        if(stamp<0){cancel();return}
        if(last==stamp)return
        if(last>=0&&stamp-last !in 1L..90L)cancel()
        val dt=if(last<0).016f else (stamp-last)*.001f
        last=stamp
        for(i in 0..1){
            val h=(if(i==0)left else right)?.takeIf{it.valid}
            val previous=tips[i]
            tips[i]=h?.index
            if(h==null||previous!=null&&(previous-h.index).length()>.29f){
                if(i==0)walking=false
                if(owner==i){owner=null;track.clear()}
                if(perch==i)perch=null
                armed[i]=false;speed[i]=V();tips[i]=null
                continue
            }
            if(previous!=null)speed[i]=speed[i]*.63f+((h.index-previous)*(1f/dt)).cap(4f)*.37f
            if(h.open){armed[i]=true;if(i==0)walking=false}
            if(owner==i){
                if(h.open)release(speed[i])
                else {guide=h.center+V(0f,.009f);record(h.center)}
                continue
            }
            if((h.index-seal).length()<.145f)unlocked=true
            if(!h.shut&&speed[i].length()>1.15f&&(h.index-guide).length()<.36f&&owner==null){
                scatter=1f;gust=speed[i].cap(2f);flight=.78f;launch=gust;perch=null
            }
            if(!h.shut||!armed[i])continue
            armed[i]=false
            val fruit=beds.indices.firstOrNull{!seeds[it]&&growth[it]>=.99f&&(fruit(it)-h.center).length()<.105f}
            if(fruit!=null){seeds[fruit]=true;continue}
            if(owner==null&&((h.center-guide).length()<.099f||
                    (1..16).any{(h.center-dancer(it)).length()<.051f})){
                walking=false;scatter=0f
                owner=i;perch=null;flight=0f
                guide=h.center+V(0f,.009f)
                track.clear();record(h.center)
            }else if(i==0&&owner==null)walking=true
        }
    }
    fun advance(dt:Float){
        val h=dt.coerceIn(0f,.1f)
        if(h<=0)return
        time+=h
        scatter=max(0f,scatter-h*.69f)
        phase+=h*(if(looping).39f else .24f)
        display=max(0f,display-h)
        val l=tips[0];val r=tips[1]
        if(owner==null){
            // Left remains available for locomotion. It can take the visitor
            // from the right but does not passively attract it while walking.
            if(flight>0f){
                guide+=launch*h
                launch*=exp(-3.2f*h)
                flight=max(0f,flight-h)
            }else{
                val target=r?.takeIf{it.y>.54f}?.plus(V(0f,.012f))
                val idle=here+V(sin(time*1.67f)*.37f,1.38f+sin(time*2.4f)*.11f,-.76f)
                if(target==null||perch!=null&&(guide-target).length()>.15f)perch=null
                if(target!=null&&(guide-target).length()<.028f)perch=1
                guide=if(perch!=null)requireNotNull(target)
                    else guide+((target?:idle)-guide).cap(2.6f*h+(target?.let{(it-guide).length()}?:0f)*h)
            }
            if(l!=null&&r!=null&&display>0&&perch!=null){
                val f=((l-r).length()/.36f).coerceIn(.72f,3.5f)
                scale+=(f-scale)*(1f-exp(-6*h))
            }
        }
        if(linked)bridge=min(1f,bridge+h/3.6f)
        if(unlocked)door=min(1f,door+h/2.4f)
        if(bloom)sun=min(1f,sun+h/5.6f)
        for(i in 0..1){
            val p=beds[i]
            val near=tips.any{it!=null&&near(it,p)<1.18f}||near(guide,p)<1.22f
            growth[i]=(growth[i]+h*(if(near||seeds[i])1.25f else -.22f)).coerceIn(0f,1f)
        }
        // No standing reach required: either spread your hands or raise one.
        val mimic=closeToQueen&&!walking&&owner==null&&(l!=null||r!=null)
        val width=if(mimic&&l!=null&&r!=null)((r.x-l.x)/.67f).coerceIn(0f,1f) else 0f
        spread+=(width-spread)*(1-exp(-6*h))
        for(i in 0..1){
            val p=tips[i]
            val lift=if(mimic&&p!=null)((p.y-1f)/.54f).coerceIn(0f,1f) else 0f
            val goal=max(spread,lift)
            wings[i]+=(goal-wings[i])*(1-exp(-8*h))
        }
        if(mimic&&(spread>.74f||wings.max()>.87f))awake+=h else awake=max(0f,awake-h*.6f)
        if(awake>.68f)bloom=true
        reach+=(if(mimic)h else -h).let{it*.68f}
        reach=reach.coerceIn(0f,1f)
        for(i in flock.indices){
            val p=target(i+1)
            val d=p-flock[i]
            val k=if(owner!=null||display>0f||scatter>0f)26f else 8f
            flock[i]+=d*(1f-exp(-k*h))
        }
    }
    private val flock=Array(16){target(it+1)}
    fun dancer(i:Int)=if(i in 1..16)flock[i-1] else target(i)
    // Sixteen dancers, a guide, a guardian on the west seam, and the queen.
    private fun target(i:Int):V{
        val a=i*2.399963f
        val f=time*(.66f+.053f*i)+a
        if(i==0)return guide
        if(i==17)return if(!unlocked)seal+V(.025f*sin(time*3),.022f*cos(time*2),0f)
            else seal+V(-4.55f*door, .67f*door+.14f*sin(f),.47f*sin(f))
        if(i==18)return V(sin(time*.77f)*(.36f+sun*1.6f),3.3f+sun*3.75f-reach*.58f+.17f*cos(time*1.3f),-38.9f+reach*1.12f+sun*2.4f)
        val flutter=V(.025f*sin(f),.038f*sin(f*3),.031f*cos(f))
        if(scatter>0f)return guide+V(cos(a),sin(a),-.42f*cos(f))*(.16f+1.45f*sin(PI.toFloat()*scatter))+gust*(.26f*scatter)
        if(owner!=null&&track.size>=2){
            return track[(track.lastIndex*(1f-i/17f)).toInt()]+flutter
        }
        if(remembered&&display>0f&&near(origin,here)<2.5f){
            return origin+(path(phase-i/16f)-origin)*scale+flutter*.45f
        }
        if(closeToQueen&&bloom){
            return V(4.1f*sin(f),2.5f+1.48f*cos(f*2),-35f+3.1f*cos(f))+flutter
        }
        if(linked&&bridge<1f)return V(1.7f*sin(a),1.6f+sin(f),-16f-bridge*14f+i*.18f)+flutter
        if(i<=4 && !unlocked && here.z> -8f)return seal+V(.56f+.4f*cos(f),sin(f)*.53f,sin(a)*.62f)
        if(i>10&&here.z> -10f)return V(6f*sin(f),2f+sin(f*2),-13.8f+cos(f)*1.48f)
        return guide+V(.38f*cos(f),.24f*sin(f*1.37f)+.14f,-.38f+.27f*sin(f))+flutter
    }
}
