package com.starcabin.spatial.model

import kotlin.math.*

/** Metres relative to the docking skid or the tangent plane at the ice camp. */
internal class Site(val id:SectorId) {
    val ruin=id==SectorId.BLACKHOLE_RUIN
    val ice=id==SectorId.EUROPA_CANYON
    private val body=SystemMap.bodies[id.ordinal]
    private val port=SystemMap.ports[id.ordinal]
    val up=if(ice)(port-body.at)*(1/(port-body.at).length()) else SpacePoint(y=1.0)
    // The long axis of the greenhouse points at the black hole in the orbital plane.
    private val azimuth=if(ruin)atan2(port.x-body.at.x,port.z-body.at.z) else 0.0
    private val right=if(ruin)SpacePoint(cos(azimuth),0.0,-sin(azimuth)) else if(ice)SpacePoint(up.z,0.0,-up.x)*(1/hypot(up.x,up.z)) else SpacePoint(1.0)
    private val aft=SpacePoint(-right.z*up.y,right.z*up.x-right.x*up.z,right.x*up.y)
    val origin=if(ruin)port-up*4.25-aft*98.0 else if(ice)body.at+up*(body.r+4) else SpacePoint(0.0,-4.25,-1110.0)
    val az=if(ruin)Math.toDegrees(azimuth) else if(ice)Math.toDegrees(atan2(up.x,up.z)) else 0.0
    val tilt=if(ice)Math.toDegrees(acos(up.y)) else 0.0
    val offset=if(ruin)SpacePoint() else if(ice)SpacePoint(3.8,0.0,2.2) else SpacePoint(-3.4)
    fun project(p:SpacePoint)=(p-origin).let{ SpacePoint(it.dot(right),it.dot(up),it.dot(aft)) }
    fun rotate(p:SpacePoint)=right*p.x+up*p.y+aft*p.z
    fun inertial(p:SpacePoint)=origin+rotate(p)
    val entry=project(port)
    companion object{
        val dock=Site(SectorId.SKYDOME_HANGAR)
        val camp=Site(SectorId.EUROPA_CANYON)
        val court=Site(SectorId.BLACKHOLE_RUIN)
        fun at(id:SectorId?)=when(id){dock.id->dock;camp.id->camp;court.id->court;else->null}
        fun ease(f:Double)=f.coerceIn(0.0,1.0).let{it*it*(3-2*it)}
        const val KEEL=.917
    }
}

data class LandingFix(val site:SectorId,val position:SpacePoint,val ready:Boolean,val parked:Boolean,
    val clearance:Double,val canLeave:Boolean,val pad:Boolean,val issue:String,val downward:Double,
    val radial:SpacePoint?=null,val east:SpacePoint?=null,val altitude:Double=0.0,val grade:Double=0.0,val arc:Double=0.0,
    val aiming:Boolean=false,val remaining:Double=0.0,
    val relative:SpacePoint=SpacePoint(),val latch:Double=0.0,val contactSpeed:Double=0.0)

internal class Approach(val site:Site,position:SpacePoint,resume:LandingFix?=null,private var center:Boolean=false){
    var p=site.project(position);private set
    var v=SpacePoint();private set
    var parked=resume?.parked?:false;private set
    var ready=resume?.ready?:false;private set
    var free=false;private set
    private var reason=""
    private var latch=resume?.latch?:0.0
    private var contactSpeed=resume?.contactSpeed?:0.0
    private val ice=site.ice
    private val start=p+POLE*RADIUS
    var frame=Frame(resume?.radial?:start.unit(),resume?.east?:start.unit().tangent());private set
    private val aim=if(ice)frame.attitude(-54.0) else SpacePoint()
    var altitude=start.length()-RADIUS;private set
    private var footprint=if(ice)Globe.check(frame) else Footprint(0.0,0.0,false,false)
    var arc=0.0;private set
    val clearance get()=max(0.0,(if(ice)altitude else p.y)-Site.KEEL-footprint.top)
    val canLeave get()=!parked&&if(ice)altitude>site.entry.y-900 else p.z>72
    private val pad get()=if(ice)footprint.safe else abs(p.x)<=3.45&&p.z in -2.0..5.5
    fun pause(){v=SpacePoint();stop()}
    var aiming=false;private set
    private var target:SpacePoint?=null
    fun stop(){center=false;arc=0.0;target=null;aiming=false}
    fun requestPick(){
        if(!ice||parked||!ready||clearance<2)return
        val was=aiming
        stop()
        aiming=!was
    }
    fun pointAt(eyeOffset:SpacePoint,direction:SpacePoint):Boolean{
        if(!aiming||parked)return false
        val n=Globe.trace(frame.n*(RADIUS+altitude)+eyeOffset,direction)?:return false
        stop();target=n
        return true
    }
    fun orbit(){
        if(arc>0){stop();return}
        if(ice&&ready&&!parked&&altitude>=30000){stop();arc=PI}
    }
    fun fix()=LandingFix(site.id,p,ready,parked,clearance,canLeave,pad,reason,-v.y,
        if(ice)frame.n else null,if(ice)frame.e else null,altitude,footprint.angle,arc,aiming,target?.let{frame.n.arc(it)}?:0.0,v,latch,contactSpeed)
    private fun surface(s:WorldFlight,h:Double,stick:SpacePoint){
        fun turn(a:Double,b:Double,k:Double)=SystemMap.wrap(a+SystemMap.wrap(b-a).coerceIn(-k*h,k*h))
        if(!ready){
            s.yaw=turn(s.yaw,aim.x,46.0);s.pitch=turn(s.pitch,aim.y,38.0);s.bank=turn(s.bank,aim.z,44.0)
            if(abs(SystemMap.wrap(s.yaw-aim.x))+abs(SystemMap.wrap(s.pitch-aim.y))+abs(SystemMap.wrap(s.bank-aim.z))<1e-5){
                ready=true;s.yaw=0.0;s.pitch=-54.0;s.bank=0.0
            }
            return
        }
        val (side,up,fwd)=stick
        if(parked&&up<=0)return
        if(up>0)parked=false
        if(abs(side)+abs(fwd)>.001||up!=0.0&&(arc>0||up>0))stop()
        val height=clearance;val r=RADIUS+altitude
        val lateral=min(32000.0,5+height*.19)
        val flare=Site.ease(ln(max(1.0,height)/1.35)/ln(74/1.35))
        val orbit=Site.ease(ln(max(1.0,height)/74)/ln(350000/74.0))
        s.pitch=turn(s.pitch,-30*flare-24*orbit,21.0)
        var vx=side*lateral;var vz=-fwd*lateral;var vy=up*min(32000.0,1.12+height*.56)
        val aimAt=target
        if(arc>0){
            vx=0.0;vz=-min(330000.0,r*arc*1.72)
            if(arc*r<.003){arc=0.0;vz=0.0}
        }else if(aimAt!=null){
            val distance=frame.n.arc(aimAt)
            val bx=frame.e.dot(aimAt);val bz=frame.b.dot(aimAt)
            val rate=min(max(lateral,min(230000.0,height*1.24)),distance*1.52)/max(1e-14,hypot(bx,bz))
            vx=bx*rate;vz=bz*rate
            if(distance<.015){target=null;vx=0.0;vz=0.0}
        }else if(center&&up<0&&height>100){
            vx=(frame.e.y*.74*r).coerceIn(-lateral,lateral)
            vz=(frame.b.y*.74*r).coerceIn(-lateral,lateral)
        }
        if(up>0)vy=min(vy,max(3.0,(site.entry.y+1108-altitude)*1.4))
        if(up<0)vy=max(vy,-max(.26,height*1.3))
        val k=1-exp(-h*9)
        fun damp(a:Double,b:Double)=(a+(b-a)*k).let{if(abs(it)<.0005)0.0 else it}
        vx=damp(v.x,vx);vy=damp(v.y,vy);vz=damp(v.z,vz)
        val speed=hypot(vx,vz)
        if(speed>.0001){
            val next=frame.move(vx*h,vz*h,r)
            val sample=Globe.check(next)
            if(sample.site&&!footprint.site&&height<18||sample.top+Site.KEEL>altitude-min(.20,height)+.00005){
                vx=0.0;vz=0.0;stop();reason="地势升高 · 请先爬升"
            }else{
                frame=next;footprint=sample
                if(arc>0)arc=max(0.0,arc+vz*h/r)
            }
        }
        val safe=pad&&speed<.55
        val guard=if(safe)0.0 else if(footprint.site)18.0 else 1.72
        if(up<0&&!safe)reason=when{
            footprint.site->"营地建筑区 · 移向冰原"
            !pad->"坡面过陡 · 平移找缓坡"
            else->"先停止平移"
        }
        altitude+=vy*h
        val bottom=footprint.top+Site.KEEL;val limit=bottom+min(guard,height)
        if(altitude<=limit+1e-6||safe&&up<=0&&vy<=0&&altitude-bottom<=.038){
            altitude=limit;vy=0.0
            if(safe&&up<=0){parked=true;vx=0.0;vz=0.0;s.pitch=0.0;stop()}
        }
        p=frame.n.point(altitude);v=SpacePoint(vx,vy,vz)
        val next=site.inertial(p);val delta=next-s.pos
        s.pos=next;s.velocity=delta*(1/h);s.speed=v.length();s.metres+=delta.length()
        if(up>0&&altitude>site.entry.y+1100){free=true;s.velocity=SpacePoint();s.speed=0.0}
    }
    fun step(s:WorldFlight,h:Double,stick:SpacePoint){
        reason=""
        if(ice)return surface(s,h,stick)
        fun axis(a:Double,b:Double,k:Double)=a+SystemMap.wrap(b-a).coerceIn(-k*h,k*h)
        if(!ready){
            val y=-site.az;val t=0.0
            s.yaw=SystemMap.wrap(axis(s.yaw,y,46.0));s.pitch=axis(s.pitch,t,38.0);s.bank=axis(s.bank,0.0,42.0)
            if(abs(s.yaw-y)+abs(s.pitch-t)+abs(s.bank)<1e-6){ready=true;s.yaw=y;s.pitch=0.0}
            return
        }
        val (side,up,fwd)=stick
        if(parked&&up<=0)return
        if(up>0){parked=false;latch=0.0}
        val height=clearance
        // The vessel is attitude-stabilised relative to the port. Inside the
        // capture envelope, hold down for limited RCS translation then flare.
        val trim=up<0&&pad&&side==0.0&&fwd>=0
        val rate=(1.05+(p.z-6)*.15).coerceIn(1.05,3.5)
        var vx=side*rate
        var vz=0.0
        var vy=up*2.3
        if(fwd>0){
            val blocked=p.z>=22.6&&(p.x !in -4.8..6.9||p.y !in 2.32..7.4)
            val travel=max(0.0,p.z-(if(blocked)22.6 else 0.0))
            vz=-fwd*minOf(14.0,max(0.0,p.z*1.1),sqrt(5.6*travel))
            if(up==0.0&&p.z>=22.6)vy=((4.25-p.y)*.94).coerceIn(-3.5,3.5)
            if(side==0.0&&p.z>6)vx=(-p.x*.76).coerceIn(-rate,rate)
        }else if(fwd<0)vz=-fwd*minOf(15.0,1.25+max(0.0,p.z)*1.15,max(1.0,(145-p.z)*1.6))
        if(trim){
            vx=(-1.65*p.x).coerceIn(-1.35,1.35)
            vz=(-1.65*p.z).coerceIn(-1.65,1.65)
        }
        val speed=hypot(v.x,v.z)
        val centered=hypot(p.x,p.z)<.09&&speed<.12
        val safe=trim&&hypot(p.x,p.z)<.45&&speed<.65
        if(up>0)vy*=((5-p.y)*1.2).coerceIn(0.0,1.0)
        if(up<0){
            reason=when{
                p.z>=22.6&&p.y>7.4->"降低到库门高度"
                p.z>5.5->if(site.ruin)"先驶入蝶梦庭" else "先前进至 07 泊位"
                !pad->if(p.x<0)"向右移" else "向左移"
                side!=0.0||fwd<0->"松开平移，保持下推"
                safe->"缓降 · 保持下推"
                else->"对正 · 保持下推"
            }
            vy=if(safe)-min(1.65,.115+height*1.55) else if(p.z>=22.6)-((p.y-2.8)*1.6).coerceIn(0.0,2.3) else 0.0
        }
        if(p.z<7.6&&height<.2&&!trim){
            vx=0.0;vz=0.0
            if(side!=0.0||fwd!=0.0)reason="先升高"
        }
        val k=1-exp(-h*9)
        fun damp(a:Double,b:Double)=(a+(b-a)*k).let{if(abs(it)<.0005)0.0 else it}
        vx=damp(v.x,vx);vy=damp(v.y,vy);vz=damp(v.z,vz)
        if(safe)vy=max(vy,-.145-height*1.85)
        var x=p.x+vx*h;var y=p.y+vy*h;var z=p.z+vz*h
        if(z<22.6&&p.z>=22.6&&(x !in -4.8..6.9||y !in 2.32..7.4)){
            z=22.6;vz=0.0;reason="库门净空不足"
        }
        if(p.z<=7.6&&z>7.6&&p.y<2.32){z=7.6;y=p.y;vz=0.0;reason="请先升高"}
        val left=if(z<22.6)-4.8 else min(p.x,-32.0);val right=if(z<22.6)6.9 else max(p.x,32.0)
        if(x !in left..right){x=x.coerceIn(left,right);vx=0.0;reason="靠近侧壁"}
        val lo=if(z>=22.6)min(2.37,p.y) else if(z>7.6)2.32 else Site.KEEL-.05
        val hi=if(z<22.6)7.4 else max(35.0,p.y)
        if(y !in lo..hi){y=y.coerceIn(lo,hi);vy=0.0}
        if(z< -2.0){z=-2.0;vz=0.0;reason="已到泊位尽头"}
        val guard=if(up>0)0.0 else min(height,if(safe){if(centered)0.0 else .2}else 1.45)
        if(z<22.6&&y<=Site.KEEL+guard&&up<=0){
            if(latch==0.0&&safe&&guard==0.0)contactSpeed=max(0.0,-vy)
            y=Site.KEEL+guard;vy=0.0
        }
        if(y==Site.KEEL&&centered&&up<=0&&(safe||latch>0)){
            vx=0.0;vy=0.0;vz=0.0;latch=min(1.0,latch+h/.7)
            if(latch==1.0){parked=true;s.pitch=0.0}
        }else latch=0.0
        p=SpacePoint(x,y,z);v=SpacePoint(vx,vy,vz)
        val next=site.inertial(p)
        val delta=next-s.pos
        s.pos=next;s.velocity=site.rotate(v);s.speed=v.length();s.metres+=delta.length()
        if(z>144){free=true;s.velocity=SpacePoint();s.speed=0.0}
    }
}
