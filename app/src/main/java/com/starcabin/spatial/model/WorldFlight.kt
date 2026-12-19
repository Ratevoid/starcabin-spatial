package com.starcabin.spatial.model

import kotlin.math.*

/** Double-precision inertial coordinates, in metres. No stage or HMD transform lives here. */
data class SpacePoint(val x:Double=0.0,val y:Double=0.0,val z:Double=0.0){
    operator fun plus(b:SpacePoint)=SpacePoint(x+b.x,y+b.y,z+b.z)
    operator fun minus(b:SpacePoint)=SpacePoint(x-b.x,y-b.y,z-b.z)
    operator fun times(k:Double)=SpacePoint(x*k,y*k,z*k)
    fun dot(b:SpacePoint)=x*b.x+y*b.y+z*b.z
    fun length()=sqrt(dot(this))
    val yaw get()=Math.toDegrees(atan2(x,-z))
    val pitch get()=Math.toDegrees(atan2(y,hypot(x,z)))
    fun plot():SpacePoint {
        val n=.868*tanh(-z/680)+.132*asinh(-z/4000)/10.4
        return SpacePoint((.205*asinh(x/1200)/12.6-.018).coerceIn(-.225,.225),
            (.116*n*(if(z>0).45 else 1.0)-.035).coerceIn(-.108,.12),.049)
    }
}

internal object SystemMap {
    data class Body(val at:SpacePoint,val r:Double,val unit:Double,val guard:Double=r)
    val bodies=listOf(
        Body(SpacePoint(3000000.0,1530000.0,-8900000.0),2900000.0,180.0),
        Body(SpacePoint(z=-1220.0),88.0,22.0),
        Body(SpacePoint(-6400000.0,1680000.0,-12500000.0),940000.0,3.0),
        Body(SpacePoint(190000000.0,21000000.0,60000000.0),3360000.0,11.2,14800000.0),
        Body(SpacePoint(162560000.0,-610000.0,46000000.0),1300000.0,14.5))
    val ports=listOf(SpacePoint(),SpacePoint(z=-1020.0),SpacePoint(-5760000.0,1512000.0,-11250000.0),SpacePoint(165300000.0,18270000.0,52200000.0))
    val zones=doubleArrayOf(10.0,32.0,12000.0,32.0)
    val halt=doubleArrayOf(.52,2.0,100.0,2.0)
    fun speed(t:Double)=when {
        t<=.25->20*t
        t<=.50->5*8.0.pow((t-.25)*4)
        t<=.75->40*25.0.pow((t-.5)*4)
        else->1000*32.0.pow((t-.75)*4)
    }
    fun wrap(x:Double)=((x+540)%360+360)%360-180
    fun distance(d:Double)=if(d<1000)"${d.roundToInt()} m" else if(d<10000)"${(d*.01).roundToInt()*.1f} km" else "${(d/1000).roundToInt()} km"
}

data class FlightFix(
    val at:SpacePoint=SpacePoint(),val heading:Double=0.0,val pitch:Double=0.0,
    val goal:SectorId=SectorId.SKYDOME_HANGAR,val near:SectorId?=SectorId.SATURN_RINGS,
    val guided:Boolean=false,val avoiding:Boolean=false,val closing:Double=0.0,
    val metres:Double=0.0,val speed:Double=0.0,val landing:LandingFix?=null,
){
    fun range(to:SectorId=goal)=(SystemMap.ports[to.ordinal]-at).length()
    fun bearing(to:SectorId=goal)=SystemMap.wrap((SystemMap.ports[to.ordinal]-at).yaw-heading)
    fun elevation(to:SectorId=goal)=(SystemMap.ports[to.ordinal]-at).pitch-pitch
    fun cue(to:SectorId=goal):String{
        val x=bearing(to);val y=elevation(to)
        val h=when{range(to)<2->"已到达";abs(x)<1->"正前";x<0->"左 ${(-x).roundToInt()}°";else->"右 ${x.roundToInt()}°"}
        val v=when{abs(y)<1||range(to)<2->"";y>0->"  ↑ ${y.roundToInt()}°";else->"  ↓ ${(-y).roundToInt()}°"}
        return SystemMap.distance(range(to))+"  ·  "+h+v
    }
}

internal class WorldFlight(initial:SpacePoint=SpacePoint(),resume:FlightFix=FlightFix()) {
    var pos=initial
    var velocity=SpacePoint()
    var yaw=resume.heading
    var pitch=resume.pitch
    var bank=0.0
    var metres=resume.metres
    var seconds=0.0;private set
    var speed=0.0
    var goal=resume.goal;private set
    var approach=resume.landing?.let{Approach(requireNotNull(Site.at(it.site)),initial,it)};private set
    var jets=SpacePoint()
    private var entering=false
    private var enteringIce=false
    private var homeApproach=false
    private var outbound=false
    var near=approach?.site?.id?:zone();private set
    var guided=false;private set
    var jump=false;private set
    var braking=false;private set
    var boost=0.0;private set
    var pinnedArrival:SectorId?=null;private set
    var startRange=1.0;private set
    private var via:SpacePoint?=null
    private var radius=0.0
    private var turn=0.0
    private var climb=0.0
    fun range(id:SectorId=goal)=(SystemMap.ports[id.ordinal]-pos).length()
    private fun zone()=SectorId.entries.firstOrNull{range(it)<=SystemMap.zones[it.ordinal]}
    fun fix()=FlightFix(pos,yaw,pitch,goal,near,guided,via!=null,
        velocity.dot(SystemMap.ports[goal.ordinal]-pos)/max(1e-8,range()),metres,speed,approach?.fix())
    fun release(){guided=false;jump=false;via=null}
    fun brake(){release();approach?.stop();jets=SpacePoint();braking=approach==null;boost=0.0}
    fun normal(){jump=false}
    fun park(){
        release();jets=SpacePoint();approach?.pause();boost=0.0;braking=false;bank=0.0;turn=0.0;climb=0.0
        velocity=SpacePoint();speed=0.0;pinnedArrival=null
    }
    private fun leave(a:Approach){
        if(a.ready&&a.site.ice){
            val attitude=a.frame.attitude(pitch)
            yaw=attitude.x;pitch=attitude.y;bank=attitude.z
        } else bank=0.0
        outbound=a.site.ice;approach=null;entering=false;jets=SpacePoint();turn=0.0;climb=0.0;near=zone()
    }
    fun aim(id:SectorId,guide:Boolean,fast:Boolean){
        approach?.let{ if(!it.canLeave)return;leave(it) }
        entering=false
        release();outbound=false;goal=id;guided=guide;jump=guide&&fast;braking=false;startRange=max(1.0,range())
    }
    private fun path():SpacePoint {
        val end=SystemMap.ports[goal.ordinal]
        via?.let{if((it-pos).length()>max(3.0,radius*.06))return it}
        via=null
        val delta=end-pos
        val d=delta.length()
        if(d<1)return end
        val f=delta*(1/d)
        var best=d
        for(b in SystemMap.bodies){
            val v=b.at-pos;val t=v.dot(f);val r=b.guard*1.09+4
            if(t<=0||t>=best)continue
            var side=f*t-v
            if(side.length()>=r)continue
            if(side.length()<.1)side=SpacePoint(f.z,0.0,-f.x)
            if(side.length()<.001)side=SpacePoint(1.0)
            via=b.at+side*(r*1.6/side.length())-f*(r*.55)
            radius=r;best=t
        }
        return via?:end
    }
    fun advance(dt:Float,throttle:Float,stick:Float,lift:Float) {
        pinnedArrival=null
        if(!dt.isFinite() || dt<=0 || dt>.55f)return
        if(abs(stick)>.035f||abs(lift)>.035f||throttle<=.0001f)release()
        var left=dt.toDouble()
        while(left>1e-9){
            val h=min(left,1.0/60)
            integrate(h,throttle.coerceIn(0f,1f).toDouble(),stick.toDouble(),lift.toDouble())
            left-=h
        }
    }
    private fun integrate(h:Double,power:Double,stick:Double,lift:Double){
        seconds+=h
        approach?.let{a->
            near=a.site.id
            val control=if(abs(stick)>.018||abs(lift)>.018||power>.005)SpacePoint(stick,lift,power) else jets
            a.step(this,h,control)
            if(a.free)leave(a)
            return
        }
        val d=range()
        val delta=(if(guided)path() else SystemMap.ports[goal.ordinal])-pos
        val r=delta.length()
        val sx=if(guided)(SystemMap.wrap(delta.yaw-yaw)*2.6).coerceIn(-44.0,44.0) else stick*40
        val sy=if(guided)((delta.pitch-pitch)*2.6).coerceIn(-32.0,32.0) else lift*28
        val blend=1-exp(-h*9)
        turn+=(sx-turn)*blend;climb+=(sy-climb)*blend
        yaw=SystemMap.wrap(yaw+turn*h)
        pitch=(pitch+climb*h).coerceIn(-89.99,89.99)
        bank+=(turn*.29-bank)*(1-exp(-h*4.2))
        val y=Math.toRadians(yaw);val p=Math.toRadians(pitch)
        val f=SpacePoint(sin(y)*cos(p),sin(p),-cos(y)*cos(p))
        val aligned=!guided||f.dot(delta)/max(r,1e-8)>.994
        var v=if(braking||!aligned)0.0 else SystemMap.speed(power)
        val boosting=jump&&guided&&aligned&&!braking&&d>300
        boost=if(boosting)min(1.0,boost+h*1.55) else max(0.0,boost-h*3.6)
        if(boosting)v=max(v,min(45000000.0,r*1.35)*boost)
        for(body in SystemMap.bodies){
            val q=body.at-pos
            if(f.dot(q)>0)v=min(v,max(0.0,q.length()-body.guard-6)*(if(boosting)1.25 else .52))
        }
        if(!boosting)v=min(v,9+.38*min(range(SectorId.SKYDOME_HANGAR),range(SectorId.SATURN_RINGS)))
        if(guided)v=min(v,r*(if(boosting)1.35 else .82))
        val g=1-exp(-h*when{boosting->9.0;braking||speed>max(v*2,50.0)->7.0;else->3.4})
        val old=pos
        velocity+=(f*v-velocity)*g
        pos+=velocity*h
        for(body in SystemMap.bodies){
            val q=pos-body.at;val rad=body.guard+5
            if(q.length()>=rad)continue
            val n=q*(1/max(1e-8,q.length()))
            pos=body.at+n*rad
            velocity-=n*min(0.0,velocity.dot(n))
        }
        metres+=(pos-old).length();speed=velocity.length()
        val was=near;near=zone()
        val alt=(pos-SystemMap.bodies[2].at).length()-RADIUS
        if(alt>500000)outbound=false
        val crossed=!guided&&alt<(if(outbound)449000.0 else 464000.0)
        if(entering&&enteringIce||crossed)near=SectorId.EUROPA_CANYON
        val handDock=!guided&&(crossed||Site.at(near)!=null&&was!=near&&!outbound)
        if(!braking&&(handDock||guided&&range()<SystemMap.halt[goal.ordinal])){
            pinnedArrival=if(handDock)near else goal
            entering=Site.at(pinnedArrival)!=null;enteringIce=pinnedArrival==SectorId.EUROPA_CANYON
            homeApproach=guided&&enteringIce
            brake()
        }
        if(braking&&speed<.03){velocity=SpacePoint();speed=0.0;if(pinnedArrival==null)braking=false
            if(entering)Site.at(near)?.let{
                approach=Approach(it,pos,center=homeApproach);goal=it.id;entering=false;braking=false;turn=0.0;climb=0.0;jets=SpacePoint()
            }
        }
    }
}
