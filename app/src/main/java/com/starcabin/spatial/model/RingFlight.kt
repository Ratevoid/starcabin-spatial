package com.starcabin.spatial.model

import kotlin.math.*

/** Ship-relative scene projection shared by cruise, approach and EVA. */
internal class RingFlight(resume:FlightFix=FlightFix()) {
    companion object {
        const val TAU=6.283185307179586
        private fun ease(t:Float):Float { val u=t.coerceIn(0f,1f);return u*u*(3f-2f*u) }
        private fun flightStep(seconds:Float)=if(seconds.isFinite() && seconds in 0f..0.55f)seconds else 0f
    }
    class FlightBody(val name:String) {
        var x=0f;var y=0f;var z=0f
        var pitch=0f;var yaw=0f;var roll=0f
        var scale=1f
    }
    class Stream(val body:FlightBody, val lateral:Float,val height:Float,
                 val atStart:Float,val far:Float,val back:Float,
                 val drift:Float,val spin:Float,val group:Int)
    val streams=buildList {
        val start=floatArrayOf(10.8f,21.1f,31.6f,1.4f)
        val arm=floatArrayOf(-3.82f,3.58f,-4.39f,4.12f)
        val rise=floatArrayOf(.53f,-.21f,-.62f,.4f)
        for(i in 0..3)add(Stream(FlightBody("IceKeel$i"),arm[i],rise[i],start[i],
            38f,4f,1f,if(i%2==0)7.3f else -5.6f,0))
        val offsets=floatArrayOf(2.84f,-7.1f,-3.62f,5.7f,3.3f,-5.1f,7.45f,-2.96f,-6.28f,4.81f,-4.12f,6.13f)
        for(i in 0..11){
            val x=offsets[i]
            add(Stream(FlightBody("Shepherd$i"),x,x*.142f+.56f*sin(i*4.137f),
                2.95f+(i*17.77f)%45f,43.5f+i%3,5.3f,.82f+.042f*(i%7),if(i%3==1)-10.2f else 8.4f,1))
        }
        for(i in 0..7){
            val x=(if(i%2==0)-1f else 1f)*(4.18f+(i*7.15f)%4.75f)
            add(Stream(FlightBody("Wake$i"),x,x*.195f+.51f*cos(1.42f*i),
                4f+(i*16.78f)%41f,48f,7.5f,1.07f+.057f*(i%4),0f,2))
        }
        for(i in 0..5)add(Stream(FlightBody("IceBand$i"),0f,0f,0f,0f,0f,.775f+i*.082f,0f,3))
    }
    val world=WorldFlight(resume.at,resume)
    val attitude get()=world
    val seconds get()=world.seconds
    val metres get()=world.metres
    val relativeSpeed get()=world.speed.toFloat()
    val planet=FlightBody("Saturn")
    val relay=FlightBody("Shipyards")
    val moon=FlightBody("IcyMoon")
    val abyss=FlightBody("Dyson")
    val ember=FlightBody("LavaMoon")
    val field=listOf(planet,relay,moon,abyss,ember)
    val windowMoon=FlightBody("PortSatellite")
    var secondsInRoom=0.0;private set
    var roomPlanetOffset=0f;private set
    var habitatYaw=0f;private set
    var scopeYaw=0f;private set
    val skyYaw=-6f
    val keyIntensity=1050f
    var iceBounce=0f;private set
    var bounceX=0f;private set
    private var otherTime=0.0
    fun room(dt:Float) {
        secondsInRoom+=flightStep(dt)
        weather.at(seconds+otherTime+secondsInRoom)
        val a=(secondsInRoom*.103%TAU).toFloat()+.56f
        roomPlanetOffset=.096f*sin((secondsInRoom*.041).toFloat())
        // The satellite passes behind the planet and stays between the front
        // gasket and the back photograph throughout its elliptical path.
        windowMoon.x=.155f+.394f*cos(a)+roomPlanetOffset
        windowMoon.y=.042f+.095f*cos(a)+.055f*sin(a)
        windowMoon.z=-.249f+.127f*sin(a)
        windowMoon.yaw=(secondsInRoom*3.2%360).toFloat()
    }


    class Weather {
        var clouds=0f;private set
        var spokes=0f;private set
        var outer=0f;private set
        fun at(t:Double) {
            clouds=(t*.0094%360.0).toFloat()
            spokes=(t*.0057%360.0).toFloat()
            outer=(t*.0038%360.0).toFloat()
        }
    }
    val weather=Weather()
    init { project() }
    fun horizon(elapsed:Float) {
        otherTime+=flightStep(elapsed)
        project()
    }
    fun advance(elapsed:Float,throttle:Float,stickX:Float,stickY:Float) {
        world.advance(elapsed,throttle,stickX,stickY)
        project()
    }

    // The compositor clips far geometry. Compress depth *after* subtracting the ship in
    // double precision. Multiply radius by the very same ratio to preserve angular size.
    private fun project(){
        val time=seconds+otherTime+secondsInRoom
        weather.at(time)
        for((i,body) in SystemMap.bodies.withIndex()){
            val delta=body.at-world.pos
            val d=delta.length().coerceAtLeast(.001)
            val scale=if(d<=75)1.0 else (75+168*(1-1/(1+ln(d/75)*.17)))/d
            val v=delta*scale
            val b=field[i]
            b.x=v.x.toFloat();b.y=v.y.toFloat();b.z=v.z.toFloat()
            b.scale=(body.r/body.unit*scale).toFloat()
        }
        planet.pitch=14f;planet.yaw=-21f
        relay.pitch=29.22f;relay.yaw=-27.5f;relay.roll=-13.18f
        moon.pitch=17.19f;moon.yaw=32.66f;moon.roll=10.31f
        abyss.pitch=4.58f;abyss.yaw=-107.55f;abyss.roll=8.59f
        ember.pitch=6.3f;ember.yaw=2.86f;ember.roll=-5.16f
        habitatYaw=(time*2.68%360).toFloat()
        scopeYaw=46f*sin((time*.158).toFloat())
        iceBounce=0f
        for((k,s) in streams.withIndex()){
            val a=s.atStart
            val v=if(k<24)SpacePoint(s.lateral+.078*a,.6+s.height-.021*a,-a.toDouble())
                else SpacePoint((k-26.5)*17,2.0+(k-26)*6,-92.0-(k-24)*31)
            val q=v-world.pos;val p=s.body
            p.x=q.x.toFloat();p.y=q.y.toFloat();p.z=q.z.toFloat()
            p.scale=if(q.length()<340)1f else .0001f
            if(s.spin!=0f) {
                val angle=(s.spin*time*.37%360).toFloat()
                p.pitch=angle*(if(k%2==0).44f else -.68f)
                p.yaw=angle+k*29f;p.roll=angle*(if(k%3==2)-.51f else .27f)
            }
            if(s.group==0){
                val flux=ease((55f-p.x*p.x-p.z*p.z)/40f)*ease((-p.z+2f)/3.5f)
                if(flux>iceBounce){iceBounce=flux;bounceX=p.x.coerceIn(-1f,1f)}
            }
        }
    }
}
