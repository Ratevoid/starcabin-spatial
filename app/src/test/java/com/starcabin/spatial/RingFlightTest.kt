package com.starcabin.spatial

import com.starcabin.spatial.model.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class RingFlightTest {
    @Test fun slowAndFastFrameRatesAgree(){
        fun sim(hz:Int)=RingFlight().apply{repeat(hz*7){advance(1f/hz,.5f,.29f,-.13f)}}
        val a=sim(10);val b=sim(90)
        assertTrue((a.world.pos-b.world.pos).length()<.55)
        assertEquals(a.world.yaw,b.world.yaw,.06)
        assertEquals(a.metres,b.metres,.5)
    }
    @Test fun noMotionOnPauseOrInvalidFrame(){
        val f=RingFlight()
        f.advance(.1f,1f,.1f,.1f)
        val before=f.world.fix()
        for(t in listOf(0f,Float.NaN,-1f,4f))f.advance(t,1f,1f,1f)
        assertEquals(before,f.world.fix())
    }
    @Test fun manualThrottleAloneReachesSkydomeThenBrakes(){
        val f=RingFlight()
        var power=1f
        val initialAngle=f.relay.scale/abs(f.relay.z)
        repeat(300){
            f.advance(.1f,power,0f,0f)
            if(f.world.pinnedArrival!=null)power=0f
            assertFalse(f.world.guided||f.world.jump)
        }
        assertEquals(SectorId.SKYDOME_HANGAR,f.world.near)
        assertEquals(0f,f.relativeSpeed,0f)
        assertTrue(f.metres in 988.0..1020.0)
        assertTrue(f.relay.scale/abs(f.relay.z)>initialAngle*5f)
        assertEquals(-f.metres,f.world.pos.z,.001)
    }
    @Test fun turnOnlyChangesRelativeBearing(){
        val f=RingFlight()
        fun centres()=f.field.map{listOf(it.x,it.y,it.z,it.pitch,it.yaw,it.roll,it.scale)}
        val initial=centres()
        repeat(90){f.advance(.025f,0f,1f,0f)}
        assertEquals(-86.0,f.world.fix().bearing(),1.0)
        assertEquals(initial,centres())
        repeat(270){f.advance(.025f,0f,1f,0f)}
        repeat(100){f.advance(.025f,0f,0f,0f)}
        assertEquals(0.0,f.world.fix().bearing(),.001)
        assertEquals(initial,centres())
        assertEquals(-6f,f.skyYaw,0f)
        assertTrue(f.weather.clouds>f.weather.spokes)
        assertEquals(SpacePoint(),f.world.pos)
    }
    @Test fun cockpitProjectionPreservesAngularRadiusAndDirection(){
        val f=RingFlight()
        repeat(180){
            f.advance(.2f,1f,.4f,.018f)
            for((i,body) in SystemMap.bodies.withIndex()){
                val q=body.at-f.world.pos
                val p=f.field[i]
                val draw=SpacePoint(p.x.toDouble(),p.y.toDouble(),p.z.toDouble())
                assertEquals(1.0,draw.dot(q)/(draw.length()*q.length()),.00001)
                assertEquals(body.r/q.length(),p.scale*body.unit/draw.length(),.000001)
            }
        }
    }
    @Test fun fixedBeltIsLeftBehind(){
        val f=RingFlight()
        val z=f.streams.map{it.body.z}
        assertEquals(30,f.streams.map{it.body.name}.toSet().size)
        repeat(460){f.advance(.05f,.75f,0f,0f)}
        for((i,s) in f.streams.withIndex()){
            assertEquals(z[i]-f.world.pos.z,s.body.z.toDouble(),.002)
            assertTrue(s.body.scale<.001f)
        }
    }
    @Test fun pinNeverMovesShipAndSteeringReleasesGuidance(){
        val f=WorldFlight()
        f.aim(SectorId.EUROPA_CANYON,false,false)
        repeat(80){f.advance(.2f,0f,0f,0f)}
        assertEquals(SpacePoint(),f.pos)
        f.aim(SectorId.EUROPA_CANYON,true,true)
        repeat(56){f.advance(.05f,1f,0f,0f)}
        val mid=f.pos
        assertTrue(mid.length()>1000 && f.range()>1000)
        f.normal()
        assertEquals(mid,f.pos);assertFalse(f.jump);assertTrue(f.guided)
        f.advance(.01f,1f,.2f,0f)
        assertFalse(f.guided);assertTrue(f.range()>1000)
    }
    @Test fun continuousCruiseFromStationToIceMoonWithoutWarp(){
        val f=WorldFlight(SystemMap.ports[1])
        f.aim(SectorId.EUROPA_CANYON,true,false)
        var deep=false
        repeat(1300){
            val before=f.pos
            f.advance(.4f,if(f.guided)1f else 0f,0f,0f)
            assertFalse(f.jump)
            assertTrue((f.pos-before).length()<=12800.01)
            if(f.near==null && f.speed>31000)deep=true
        }
        assertEquals(SectorId.EUROPA_CANYON,f.near)
        assertTrue(deep && f.speed==0.0 && f.range()<100)
    }
    @Test fun releasedStickActuallyReturnsToZeroAtHighFrameRates(){
        val sim=WorldFlight()
        for(hz in listOf(30,72,90,120)){
            StarCabinStore.setSteer(.34f,-.18f)
            repeat(hz*2){
                val s=StarCabinStore.state.value
                sim.advance(1f/hz,0f,s.steerX,s.steerY)
                StarCabinStore.centerStick(1f/hz)
            }
            assertEquals(0f,StarCabinStore.state.value.steerX,0f)
            assertEquals(0f,StarCabinStore.state.value.steerY,0f)
            val h=sim.yaw
            repeat(hz){sim.advance(1f/hz,0f,0f,0f)}
            assertEquals(h,sim.yaw,.0001)
        }
    }
    @Test fun rebuildingStagePreservesHeadingAndPlace(){
        val sim=WorldFlight()
        repeat(100){sim.advance(.1f,.63f,.2f,.13f)}
        sim.park()
        val parked=sim.fix()
        assertNull(parked.near)
        assertEquals(parked,RingFlight(parked).world.fix())
    }
    @Test fun miniatureTransitFitsWithinTheRealRoomWindow(){
        val f=RingFlight();var front=false;var behind=false
        repeat(3700){
            f.room(.05f)
            val m=f.windowMoon
            assertTrue(abs(m.x)<.7f && abs(m.y)<.26f && m.z in -.39f..-.10f)
            val under=abs(m.x-.254f-f.roomPlanetOffset)<.071f
            if(under && m.z>-.16f)front=true
            if(under && m.z<-.33f)behind=true
        }
        assertTrue(front && behind)
    }
}
