package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class GlobeTest {
    private fun WorldFlight.runFor(s:Int,input:SpacePoint=SpacePoint()){
        jets=input
        repeat(s*20){
            val before=pos
            advance(.05f,0f,0f,0f)
            assertTrue((pos-before).length()<16501)
            val a=approach?:return
            assertTrue((a.site.inertial(a.p)-pos).length()<.00001)
            assertTrue(a.clearance>=0)
        }
    }
    @Test fun offAxisCourseCapturesAwayFromBeacon(){
        val ship=WorldFlight()
        repeat(240){ship.advance(1f/60,0f,-24f/160,8f/112)}
        repeat(6200){ship.advance(.1f,if(ship.braking||ship.approach!=null)0f else 1f,0f,0f)}
        val a=requireNotNull(ship.approach)
        assertTrue(a.ready&&a.site.ice&&ship.range(SectorId.EUROPA_CANYON)>500000)
        val start=a.frame.n
        // At cruising altitude four seconds of strafe must clear the old 12 km cap.
        ship.runFor(9,SpacePoint(y=-1.0))
        assertTrue(start.arc(a.frame.n)<.01)
        ship.runFor(4,SpacePoint(x=1.0))
        assertTrue(start.arc(a.frame.n)>12000)
    }
    @Test fun landWalkSummitReturnAndTakeOffOnAntipode(){
        val ship=WorldFlight()
        ship.aim(SectorId.EUROPA_CANYON,true,true)
        repeat(860){ship.advance(.05f,if(ship.guided)1f else 0f,0f,0f)}
        val a=requireNotNull(ship.approach)
        a.orbit()
        val distance=ship.metres
        ship.runFor(32)
        assertTrue(a.arc==0.0&&ship.metres-distance>4e6&&a.frame.n.y< -.999999)
        ship.runFor(40,SpacePoint(y=-1.0))
        assertTrue(a.parked)
        val berth=ship.pos
        val walk=Trek(a)
        assertEquals(1120.01,walk.alt,.04)
        repeat(3200){if(walk.distance<122)walk.step(0.0,-.12,true)}
        assertEquals(1171.97,walk.alt,.08)
        assertTrue(walk.ascent>50)
        repeat(8300){if(walk.distance<640)walk.step(0.0,-.14,true)}
        assertTrue(walk.distance>639)
        repeat(12000){if(walk.distance>.25)walk.step(0.0,.14,true)}
        assertTrue(walk.distance<.25)
        assertEquals(berth,ship.pos)
        val restore=RingFlight(ship.fix()).world
        assertEquals(a.frame.n,restore.approach!!.frame.n)
        assertEquals(a.frame.e,restore.approach!!.frame.e)
        restore.runFor(47,SpacePoint(y=1.0))
        assertNull(restore.approach)
    }
    @Test fun gearContactsAcrossBothHemispheres(){
        var safe=0
        repeat(512){i->
            val y=2*(i+.5)/512-1;val r=sqrt(1-y*y)
            val n=SpacePoint(r*cos(i*2.39996),y,r*sin(i*2.39996))
            val pad=Globe.check(Frame(n))
            val pos=Site.camp.inertial(n.point(pad.top+16))
            val s=WorldFlight(pos);val a=Approach(Site.camp,pos)
            repeat(520){a.step(s,.05,SpacePoint(y=-1.0))}
            assertEquals(pad.safe,a.parked)
            if(a.parked)safe++ else assertTrue(a.clearance>1.7)
            assertTrue(a.frame.n.arc(n)<.00001)
        }
        assertEquals(152,safe)
    }
    @Test fun handPointingChoosesTerrainButNeverMovesTheShip(){
        val f=WorldFlight()
        f.aim(SectorId.EUROPA_CANYON,true,true)
        repeat(840){f.advance(.05f,if(f.guided)1f else 0f,0f,0f)}
        val a=requireNotNull(f.approach)
        a.orbit();f.runFor(30)
        val eye=SpacePoint(.03,.14,-.13)
        val picked=a.frame.move(1900.0,-10300.0).n
        val origin=a.frame.n*(RADIUS+a.altitude)+eye
        val ray=picked*(RADIUS+picked.ground())-origin
        val before=f.pos
        a.requestPick()
        assertFalse(a.pointAt(eye,a.frame.n))
        assertTrue(a.aiming&&a.pointAt(eye,ray))
        assertEquals(before,f.pos)
        assertTrue(a.fix().remaining>10000)
        f.runFor(24)
        assertTrue(a.frame.n.arc(picked)<.03&&!a.parked)
        a.requestPick()
        assertTrue(a.pointAt(eye,a.frame.b*.25-a.frame.n))
        f.runFor(1,SpacePoint(x=-1.0))
        assertEquals(0.0,a.fix().remaining,0.0)
    }
    @Test fun crossThePolesAndReturn(){
        var f=Frame(POLE)
        repeat(4800){f=f.move(0.0,-2*PI*RADIUS/4800)}
        assertTrue(POLE.arc(f.n)<.00001&&f.e.x>.99999)
    }
}
