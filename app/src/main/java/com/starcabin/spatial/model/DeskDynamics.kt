package com.starcabin.spatial.model

import kotlin.math.*

/** Desk coordinates, metres. Origin is the top surface, positive Z faces the seated pilot. */
internal data class V(val x: Float=0f, val y: Float=0f, val z: Float=0f) {
    operator fun plus(b: V) = V(x+b.x,y+b.y,z+b.z)
    operator fun minus(b: V) = V(x-b.x,y-b.y,z-b.z)
    operator fun times(k: Float) = V(x*k,y*k,z*k)
    fun length() = sqrt(x*x+y*y+z*z)
    fun cap(max: Float) = this * (max/length().coerceAtLeast(max))
}
internal data class Grip(val pos: V, val amount: Float, val roll: Float=0f, val turn: Float=0f, val palm: V?=null, val wrist:V?=null) {
    val precision get()=wrist?.let{pos.y-it.y>.066f}==true
}
internal enum class ChartStage { READY, INSERTING, PLOTTED }
internal data class TideHud(val visit: ChartStage=ChartStage.READY, val hand: String="", val instruction: String="",
                            val selected: Boolean=false)
internal class Piece(val id: String, val title: String, val start: V, val radius: Float, val height: Float,
                     val yaw0: Float=0f, val roll0: Float=0f) {
    var p=start
    var velocity=V()
    var yaw=yaw0
    var roll=0f
    var tilt=0f
    var live=true
    val center get()=p+V(y=height)
    var side=-1
    var origin=start
    var hold=Grip(V(),0f)
    var angle=yaw
    companion object { const val TRACKING_GRACE=.24f }
    var lost=0f
    var age=0f
    var spin=0f
    var gripPoint=V()
    var bearing=0f
    var liftSpeed=0f
    fun clearWeight() {bearing=0f;liftSpeed=0f}
    val paper get()=id=="Notes" || id=="Manual"
    val floating get()=id=="Seed" || id=="Shelf"
    fun reset() { clearWeight();p=start;side=-1;velocity=V();yaw=yaw0;roll=0f;tilt=0f;spin=0f;age=0f }
}

/** Direct manipulation takes priority over aim/tap. A release only commits on an observed open hand. */
internal class DeskDynamics(private val event: (String)->Unit) {
    val seed=Piece("Seed","星核",V(.116f,.315f,.12f),.041f,0f)
    val shelf=Piece("Shelf","刚打捞的藏品",V(.08f,1.444f,-.769f),.075f,.048f).apply { live=false }
    // The rest position and the pickup test share the same model coordinates.
    // The real desk keeps its original reach point. Never teleport a held seed.
    var inRingCabin = false
    private val cabinRest = V(.217f, .275f, .102f)
    val lamp=Piece("Lantern","提灯",V(.224f,0f,-.235f),.059f,.108f)
    val mug=Piece("Mug","咖啡杯",V(.344f,.009f,-.111f),.054f,.054f,-14f)
    val log=Piece("Notes","航行星图",V(.221f,.001f,-.098f),.060f,.005f,-7f)
    val manual=Piece("Manual","操作手记",V(.083f,.001f,-.098f),.060f,.003f,5f)
    val mat=Piece("Coaster","杯垫",V(.344f,0f,-.111f),.048f,.004f)
    val radio=Piece("Radio","收音机",V(-.265f,0f,-.223f),.107f,.062f,16f)
    val items=mutableListOf(seed,lamp,mug,log,manual,mat,radio,shelf)
    val focus=V(0f,.194f,-.225f)
    var halfWidth=.57f
    var halfDepth=.31f
    var visit=ChartStage.READY
        private set
    var age=0f
        private set
    var clock=0f
        private set
    var selected=false
        private set
    var hover: Piece?=null
        private set
    private val down=BooleanArray(2)
    private var remote: Piece?=null
    private var lastDrag=0f
    var quiet=0f
        private set
    val occupied get()=items.any { it.side>=0 }
    val ready get()=seed.live && (seed.p-focus).length()<.139f
    val held get()=items.firstOrNull { it.side>=0 }
    fun resetInteraction() {
        items.forEach { if(it.side>=0) { it.side=-1; it.velocity=V();it.spin=0f } }
        remote=null;hover=null;down.fill(false);selected=false
    }
    fun newSignal() {
        visit=ChartStage.READY;seed.reset();seed.live=true;age=0f;selected=false
        event("SIGNAL")
    }
    fun insert() {
        if (visit!=ChartStage.READY || !seed.live) return
        visit=ChartStage.INSERTING;age=0f;selected=false;seed.side=-1;seed.velocity=V();remote=null
        event("INSERT")
    }
    // A projected ray must never lift a sheet or flick a mug into the air.
    fun tap(id:String):Boolean {
        if (occupied || quiet>0f) return true
        when {
            id=="Seed" && seed.live && visit==ChartStage.READY -> { selected=!selected;event(if(selected) "SELECT" else "RELEASE") }
            id=="Orrery" && selected -> insert()
            id=="Retrieve" && visit==ChartStage.PLOTTED -> newSignal()
            id=="Notes" || id=="Manual" || id=="Coaster" || id=="Mug" || id=="Shelf" -> return true
            else -> return false
        }
        return true
    }
    fun drag(id:String,delta:V):Boolean {
        val a=items.firstOrNull{it.live && it.id==id} ?: return false
        if (a.paper || a===mug || a===mat || a===shelf) return true
        if (a===seed && visit!=ChartStage.READY) return true
        if (a.side in 0..1 || down.any{it} || quiet>0f) return true
        if (remote!=null && remote!=a) release(remote!!,false)
        if (a.side<0) event("DRAG_${a.id}")
        remote=a;lastDrag=clock;a.side=2;a.spin=0f
        a.p+=delta.cap(.09f);a.yaw+=delta.x*120f
        if(a==seed && abs(a.p.x)<.065f && abs(a.p.y-focus.y)<.09f) a.p=a.p.copy(z=focus.z)
        return true
    }
    private fun release(a:Piece,commit:Boolean) {
        a.clearWeight();a.side=-1;a.age=0f;quiet=.32f
        if (a==remote) remote=null
        if (!commit) {a.velocity=V();a.spin=0f}
        if (commit && a===seed && ready) insert()
        else event(if(commit) "DROP_${a.id}" else "CANCEL_${a.id}")
    }
    private fun cupOnMat()=mug.live && mat.live && mug.p.y<.025f &&
        hypot(mug.p.x-mat.p.x,mug.p.z-mat.p.z)<.043f
    private fun paperLocal(a:Piece,p:V):V {
        val q=CupHandle.orientation(a)
        return CupHandle.rotate(q.copy(x=-q.x,y=-q.y,z=-q.z),p-a.p)
    }
    private fun score(a:Piece,h:Grip):Float {
        if(a===mat && cupOnMat())return Float.MAX_VALUE
        if(a.paper){
            val v=paperLocal(a,h.pos)
            val gap=V((abs(v.x)-.048f).coerceAtLeast(0f),v.y,(abs(v.z)-.061f).coerceAtLeast(0f)).length()
            return if(gap<.025f)gap-.10f else Float.MAX_VALUE
        }
        // Closest point on an upright capsule. A short depth assist keeps back-row objects reachable.
        val u=h.pos-a.center
        if(a===mug){
            val ring=CupHandle.distance(a,h.pos)
            if(ring<.047f)return ring-.103f
        }
        val depth=if (a===shelf) .21f else if(a.floating) .04f else .155f
        val z=u.z-u.z.coerceIn(0f,depth)
        val y=(abs(u.y)-a.height*.68f).coerceAtLeast(0f)
        return sqrt(u.x*u.x+z*z+y*y)-a.radius.coerceAtMost(.084f)+.19f*abs(u.z)
    }
    private fun hand(i:Int,h:Grip?,dt:Float) {
        val a=items.firstOrNull{it.side==i}
        if(h==null || a?.live==false) {
            if(a!=null) { a.lost+=dt; if(!a.live || a.lost>Piece.TRACKING_GRACE) release(a,false) }
            if(a==null || a.side<0) down[i]=false
            return
        }
        if (a!=null) {
            a.lost=0f
            if(h.amount<.36f) { release(a,true);down[i]=false;return }
            val travel=h.pos-a.hold.pos
            a.age+=dt
            if (a===mug) {
                CupHandle.follow(a,h,dt)
                return
            }
            if(a.paper){
                // Preserve the actual point of contact in leaf space through
                // every wrist rotation, without smoothing the measured pinch.
                val wrist=((h.roll-a.hold.roll+540f)%360f-180f)
                val turn=((h.turn-a.hold.turn+540f)%360f-180f)
                val raise=(travel.y/.145f).coerceIn(0f,1f)
                a.tilt=raise*(62f-travel.z*53f).coerceIn(0f,86f)
                a.yaw=a.angle+turn
                a.roll=wrist*raise
                val old=a.p
                a.p=h.pos-CupHandle.rotate(CupHandle.orientation(a),a.gripPoint)
                a.velocity=(a.p-old).cap(.44f*dt)*(1f/dt)
                a.spin=0f
                return
            }
            val pull=(a.age*5f).coerceAtMost(1f)
            val offset=(a.hold.pos-a.origin-V(y=a.height)).cap(.24f)
            val next=a.origin+travel+offset*(pull*.82f)
            val prev=a.p
            a.p+=(next-a.p)*(1f-exp(-32f*dt))
            a.velocity=a.velocity*.63f+((a.p-prev)*(1f/dt)).cap(1.6f)*.37f
            val angle=(h.turn-a.hold.turn+540f)%360f-180f
            val yaw=a.angle+travel.x*168f+angle.coerceIn(-115f,115f)
            a.spin=((yaw-a.yaw)/dt).coerceIn(-155f,155f)
            a.yaw=yaw
            a.roll=((h.roll-a.hold.roll+540f)%360f-180f).coerceIn(-72f,72f)
            a.tilt=(-travel.z*117f).coerceIn(-48f,53f)
            return
        }
        if (h.amount<.36f) down[i]=false
        val target=items.asSequence().filter{it.live && it.side<0 && (it!=seed || visit==ChartStage.READY)}
            .minByOrNull{score(it,h)}
        if(target!=null && score(target,h)<.071f) {
            hover=target
            if(!down[i] && h.amount>.71f) {
                target.side=i;target.hold=h;target.origin=target.p;target.angle=target.yaw
                if(target.paper){
                    val pt=paperLocal(target,h.pos)
                    target.gripPoint=V(pt.x.coerceIn(-.046f,.046f),target.height,pt.z.coerceIn(-.059f,.059f))
                }
                target.clearWeight();target.lost=0f;target.age=0f;target.velocity=V();target.spin=0f;selected=false
                event("GRIP_${target.id}_$i")
            }
        }
        if(h.amount>.71f) down[i]=true
    }
    private fun floor(a:Piece,dt:Float) {
        if(a.paper && a.side in 0..1) return
        if (a.side<0) {
            a.roll*=exp(-11f*dt);a.tilt*=exp(-11f*dt)
            a.yaw+=a.spin*dt;a.spin*=exp(-7f*dt)
            a.age+=dt
            if (a.floating) {
                val anchor = if (a === seed && inRingCabin) cabinRest else a.start
                val idle=anchor+V(0f,.013f*sin(1.72f*clock),0f)
                val goal=if(a==seed && selected) V(0f,.315f,.036f) else idle
                a.velocity=(a.velocity+(goal-a.p)*(dt*14f))*exp(-6f*dt)
                a.p+=a.velocity*dt
                a.yaw+=dt*19f
                return
            }
            a.velocity+=V(y=-4.8f*dt);a.p+=a.velocity*dt
        }
        if (a==shelf) {a.p=V(a.p.x.coerceIn(-.62f,.62f),a.p.y.coerceIn(1.31f,1.99f),a.p.z.coerceIn(-1.1f,-.30f));return}
        val r=a.radius; val overhead=a.p.y>.045f && a.side>=0
        val minY=when {
            a===mat -> 0f
            a===mug -> if(hypot(a.p.x-mat.p.x,a.p.z-mat.p.z)<.045f) .009f else .001f
            else -> a.start.y.coerceAtLeast(.001f)
        }
        if(a.paper){
            val normal=CupHandle.orientation(a)
            val edge=abs(CupHandle.rotate(normal,V(x=.05f)).y)+abs(CupHandle.rotate(normal,V(z=.065f)).y)
            if(a.p.y<minY+edge){a.p=a.p.copy(y=minY+edge);a.velocity=a.velocity.copy(y=0f)*exp(-dt*14f)}
        }
        if (a.p.y<minY) {
            a.p=a.p.copy(y=minY)
            val v=a.velocity
            val inertia=exp(-14f*dt)
            a.velocity=V(v.x*inertia,if(v.y<-.24f) -v.y*.17f else 0f,v.z*inertia)
        }
        if (!overhead) {
            val x=halfWidth-r
            val z=halfDepth-r*.75f
            a.p=V(a.p.x.coerceIn(-x,x),a.p.y,a.p.z.coerceIn(-z,z))
        }
    }
    private fun separate(a:Piece,b:Piece) {
        if(a===mug && b===mat || a===mat && b===mug)return
        if(a.floating || b.floating || !a.live || !b.live || a.side>=0 && b.side>=0) return
        if(a.p.y>b.p.y+b.height*2 || b.p.y>a.p.y+a.height*2) return
        val u=(a.p-b.p).copy(y=0f)
        val gap=u.length();val dr=(a.radius+b.radius)*.96f-gap
        if(dr<=0f) return
        val normal=if(gap<.0001f) V(x=1f) else u*(1f/gap)
        val delta=a.velocity-b.velocity
        val impulse=-(delta.x*normal.x+delta.z*normal.z).coerceAtMost(0f)
        fun push(p:Piece,dir:Float){if(p.side<0){p.p+=normal*(dir*dr);p.velocity+=normal*(dir*impulse*1.12f)}}
        push(a,if(b.side<0) .5f else 1f);push(b,if(a.side<0) -.5f else -1f)
    }
    fun tick(frame:Float,left:Grip?,right:Grip?,encounter:Boolean) {
        val dt=frame.coerceIn(.001f,.085f)
        clock+=dt;quiet=(quiet-dt).coerceAtLeast(0f);hover=null
        hand(0,left,dt);hand(1,right,dt)
        if (clock-lastDrag>.23f) remote?.let{release(it,true)}
        val n=ceil(dt/.012f).toInt()
        repeat(n) {
            for(i in items.indices) {
                val a=items[i]
                if(!a.live) continue
                floor(a,dt/n)
                for(j in 0 until i) separate(a,items[j])
            }
        }
        if(!encounter) return
        age+=dt
        if(visit==ChartStage.INSERTING) {
            seed.p+=(focus-seed.p)*(1f-exp(-12f*dt))
            if(age>.75f) {
                visit=ChartStage.PLOTTED
                age=0f
                seed.live=false
                event("CHART")
            }
        }
    }
}
