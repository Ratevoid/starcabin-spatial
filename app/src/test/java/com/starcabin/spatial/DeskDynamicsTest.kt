package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*

class DeskDynamicsTest {
    private val inputs=mutableListOf<String>()
    private val d=DeskDynamics {inputs+=it}
    private fun step(n:Int,right:Grip?=null,left:Grip?=null,encounter:Boolean=true) {
        repeat(n){d.tick(.016f,left,right,encounter)}
    }
    private fun grab(p:V)=Grip(p,1f)
    private fun palm(p:V)=Grip(p,0f)
    @Test fun cabinSeedClearsLanternAndTracksTheGrabPoint() {
        d.inRingCabin = true
        step(180)
        val lampRight = (d.lamp.p.x + d.lamp.radius) / (.64f - d.lamp.p.z)
        val seedLeft = (d.seed.p.x - d.seed.radius) / (.64f - d.seed.p.z)
        assertTrue(seedLeft > lampRight)
        step(3,grab(d.seed.p))
        assertSame(d.seed,d.held)
        step(30,grab(d.focus))
        assertTrue(d.ready)
        step(1,palm(d.focus))
        assertEquals(ChartStage.INSERTING,d.visit)
    }
    @Test fun realDeskRetainsOriginalSeedPosition() {
        d.inRingCabin = true
        step(180)
        d.inRingCabin = false
        step(180)
        assertEquals(d.seed.start.x,d.seed.p.x,.001f)
        assertEquals(d.seed.start.z,d.seed.p.z,.001f)
    }
    @Test fun insertOneHanded() {
        step(3,grab(d.seed.p));assertSame(d.seed,d.held)
        step(30,grab(d.focus));assertTrue(d.ready)
        step(1,palm(d.focus));assertEquals(ChartStage.INSERTING,d.visit)
        step(91);assertEquals(ChartStage.PLOTTED,d.visit)
        step(280,palm(V(.12f,.23f,.14f)))
        assertFalse(d.seed.live)
        assertEquals(1,inputs.count { it=="CHART" })
    }
    @Test fun timeoutDoesNotCompleteTask() {
        step(1,grab(d.seed.p));step(20,grab(d.focus))
        step(6);assertTrue(d.occupied)
        step(16);assertFalse(d.occupied)
        step(230);assertEquals(ChartStage.READY,d.visit)
        assertTrue((d.seed.p-d.seed.start).length()<.022f)
    }
    @Test fun leftAndRightCanHoldDifferentThings() {
        val a=grab(d.mug.center);val b=grab(d.lamp.center)
        step(1,a,b);assertEquals(1,d.mug.side);assertEquals(0,d.lamp.side)
        step(35,a.copy(pos=a.pos+V(0f,.29f,.115f),turn=63f),b.copy(pos=b.pos+V(y=.17f)))
        assertTrue(d.mug.p.y>.25f && d.mug.yaw>40f && d.lamp.p.y>.13f)
        step(1,palm(a.pos),b)
        assertEquals(-1,d.mug.side);assertEquals(0,d.lamp.side)
        step(160)
        assertTrue(d.mug.p.y<.011f && d.lamp.p.y<.011f)
    }
    @Test fun closedHandCannotSweepThingsUp() {
        step(6,grab(V(.37f,.54f,.18f)))
        step(20,grab(d.seed.p));assertFalse(d.occupied)
        step(2,palm(d.seed.p));step(4,grab(d.seed.p));assertTrue(d.occupied)
    }
    @Test fun twoHandsOnlyOneOwner() {
        val p=grab(d.seed.p);step(12,p,p)
        assertEquals(1,inputs.count{it.startsWith("GRIP")})
        d.resetInteraction();assertFalse(d.occupied)
    }
    @Test fun reboundAndSeparation() {
        d.lamp.p=V(.17f,.001f,-.048f)
        d.mug.p=d.lamp.p
        d.mug.velocity=V(x=1.2f)
        step(120)
        assertTrue((d.mug.p-d.lamp.p).length()>.1f)
        assertTrue(d.mug.p.x<=.57f-d.mug.radius)
        assertTrue(d.mug.velocity.length()<.05f)
    }
    @Test fun tapRouteAndManualRetrieval() {
        d.tap("Seed");assertTrue(d.selected)
        d.tap("Orrery");step(110,encounter=false)
        assertEquals(ChartStage.INSERTING,d.visit)
        step(80);assertEquals(ChartStage.PLOTTED,d.visit)
        assertFalse(d.tap("Seed"))
        assertTrue(d.tap("Retrieve"));assertTrue(d.seed.live)
        assertEquals(ChartStage.READY,d.visit)
    }
    @Test fun extraMotionAfterReleaseDoesNotTeleport() {
        step(6,grab(d.seed.p))
        step(1,palm(d.focus))
        assertEquals(ChartStage.READY,d.visit)
        assertFalse(d.occupied)
    }
    @Test fun shelfObjectReturnsToItsCase() {
        d.items.forEach{it.live=it==d.shelf}
        val p=d.shelf.center
        step(3,grab(p));step(57,grab(p+V(.16f,.12f,.23f)))
        assertTrue(d.shelf.p.z>-.6f)
        step(200,palm(p));assertTrue((d.shelf.p-d.shelf.start).length()<.03f)
    }
}
