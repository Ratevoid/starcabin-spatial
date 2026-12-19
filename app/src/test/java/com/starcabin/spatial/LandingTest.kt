package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.abs

class LandingTest {
    private val up=SpacePoint(y=1.0)
    private val down=SpacePoint(y=-1.0)
    private val forward=SpacePoint(z=1.0)
    private fun WorldFlight.move(direction:SpacePoint,seconds:Int) {
        jets=direction
        repeat(seconds*20) {
            val was=pos
            advance(.05f,0f,0f,0f)
            val a=approach?:return
            assertTrue(a.clearance>=0 && a.clearance.isFinite())
            assertTrue((pos-a.site.inertial(a.p)).length()<.000001)
            assertTrue((pos-was).length()<if(a.site.ice)1601.0 else .85)
        }
    }
    private fun dock():WorldFlight {
        val f=WorldFlight()
        repeat(640){ f.advance(.05f,if(f.approach==null&&!f.braking)1f else 0f,0f,0f) }
        assertEquals(SectorId.SKYDOME_HANGAR,f.near)
        assertTrue(f.approach!!.ready)
        return f
    }
    private fun land():WorldFlight {
        val f=WorldFlight()
        f.aim(SectorId.EUROPA_CANYON,true,true)
        repeat(820){ f.advance(.05f,if(f.guided)1f else 0f,0f,0f) }
        assertTrue(f.approach!!.ready)
        assertTrue(f.approach!!.clearance>470000)
        f.move(down,17)
        f.move(SpacePoint(),3)
        val paused=f.pos
        assertTrue(f.approach!!.clearance in 1000.0..60000.0)
        f.move(SpacePoint(),3)
        assertEquals(paused,f.pos)
        f.move(down,25)
        assertTrue(f.approach!!.parked)
        assertTrue(abs(f.pitch)<.001)
        return f
    }
    @Test fun highAndLowApproachesRecoverBeforeTheDoor() {
        for(level in listOf(-21.0,32.0)) {
            val s=Site.dock
            val f=WorldFlight(s.inertial(SpacePoint(4.0,level,91.0)))
            val dock=Approach(s,f.pos)
            var crossing=100.0
            repeat(1500){
                val before=f.pos
                val z=dock.p.z
                dock.step(f,1.0/72,forward)
                assertTrue((before-f.pos).length()<16.0/72)
                if(z>15.5&&dock.p.z<=15.5)crossing=f.speed
            }
            assertTrue(crossing<10.5&&dock.fix().pad&&!dock.parked)
        }
    }
    @Test fun noTouchdownBeforeEnteringAndNoWarpWhileParked() {
        val f=dock()
        f.move(down,5)
        assertFalse(f.approach!!.parked)
        assertTrue(f.approach!!.p.z>60)
        f.move(forward,15)
        f.move(SpacePoint(),2)
        assertTrue(f.approach!!.fix().pad)
        assertFalse(f.approach!!.parked)
        f.move(down,6)
        assertTrue(f.approach!!.parked)
        val before=f.pos
        f.aim(SectorId.EUROPA_CANYON,true,true)
        f.move(SpacePoint(x=1.0),4)
        assertEquals(before,f.pos)
        assertFalse(f.guided)
        assertFalse(f.jump)
        assertEquals(Site.KEEL,f.approach!!.p.y,1e-6)
        f.move(up,4)
        f.move(SpacePoint(z=-1.0),20)
        assertNull(f.approach)
    }
    @Test fun misalignedApproachStopsOutsideDoor() {
        val f=dock()
        f.move(SpacePoint(1.0),4)
        f.move(SpacePoint(x=1.0,z=1.0),12)
        assertEquals(22.6,f.approach!!.p.z,.001)
        assertFalse(f.approach!!.parked)
    }
    @Test fun iceHoversLandsRestoresAndTakesOff(){
        val f=land()
        val restored=RingFlight(f.fix()).world
        assertTrue(restored.approach!!.parked)
        assertEquals(f.pos,restored.pos)
        restored.move(up,44)
        assertNull(restored.approach)
        assertTrue(restored.range(SectorId.EUROPA_CANYON)>1099)
    }
    @Test fun crewWalksOnDeckAndIceWithoutMovingShip(){
        val s=dock()
        s.move(forward,16);s.move(down,6)
        for(f in listOf(s,land())){
            val a=f.approach!!
            val before=f.pos
            val w=WalkingDeck()
            w.boarding(a);w.cross(1f,true)
            assertTrue(w.atHatch())
            w.toggleDestination()
            repeat(120){ w.walk(.05f,null,0f) }
            assertFalse(w.atHatch())
            val target=if(w.ice)V(2.45f,0f,-3.14f) else V(4.4f,0f,-3.2f)
            assertTrue((w.authored()-target).length()<1.5f)
            w.home()
            repeat(120){ w.walk(.05f,null,0f) }
            assertTrue(w.atHatch())
            assertEquals(before,f.pos)
            w.cross(1f,false)
            assertEquals(0f,w.offset(.8f).length(),.0001f)
        }
    }
}
