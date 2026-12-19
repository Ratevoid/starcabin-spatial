package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*

class FlightPanelTest {
    @Test fun everyKeyHasOneFrontContactAndAnAction() {
        assertEquals(13,PilotKey.entries.size)
        assertEquals(listOf(.25f,.5f,.75f,1f),PilotKey.entries.mapNotNull{it.power})
        assertEquals(listOf(0,1,2,3),PilotKey.entries.mapNotNull{it.preset})
        for(k in PilotKey.entries){
            assertEquals(k,PilotKey.target("Interact_Deck_"+k.name))
            assertTrue(k.distance(k.center+k.outward*.006f)<.001f)
            assertTrue(k.distance(k.center-k.outward*.012f)>.01f)
            assertTrue(k.distance(k.center+k.outward*.04f)>.01f)
        }
        assertNull(PilotKey.target("Seat_Roof"))
    }
    @Test fun movingBetweenKeysWithoutRetractionDoesNotDoubleFire() {
        val c=KeyContact()
        for(k in PilotKey.entries){
            assertEquals(k,c.sample(k,true))
            repeat(80){assertNull(c.sample(k,true))}
            assertNull(c.sample(null,true))
            assertNull(c.sample(PilotKey.Lamp,true))
            assertNull(c.sample(null,false));assertNull(c.latch)
        }
    }
    @Test fun brakeNeverLaunchesOrAccidentallyReturnsToMR(){
        val b=CruiseBrake()
        for(t in listOf(.25f,.5f,.75f,1f)){
            assertEquals(0f,b.toggle(t))
            assertEquals(t,b.toggle(0f))
        }
        b.toggle(.75f);b.watch(.5f);assertNull(b.saved)
        assertEquals(0f,b.toggle(.17f))
    }
    @Test fun aRayCannotSuspendARealObject() {
        val d=DeskDynamics{}
        for(a in listOf(d.log,d.manual,d.mug,d.mat)){
            val start=a.p
            assertTrue(d.tap(a.id));assertTrue(d.drag(a.id,V(y=.20f)))
            assertEquals(start,a.p);assertFalse(d.occupied)
        }
    }
    @Test fun eitherHandCanTakeOneSheetWhileTheOtherStaysOnTheTable(){
        for(aid in listOf("Manual","Notes"))for(side in 0..1){
            val d=DeskDynamics{}
            val a=d.items.first{it.id==aid}
            val other=if(a===d.log)d.manual else d.log
            val start=other.p;val home=a.center
            fun sample(p:V,force:Float){
                val h=Grip(p,force)
                d.tick(.016f,h.takeIf{side==0},h.takeIf{side==1},false)
            }
            sample(home,0f);sample(home,1f)
            assertEquals(aid,a.id);assertEquals(side,a.side)
            repeat(35){sample(home+V(y=.18f),1f)}
            assertTrue(a.p.y>.15f);assertTrue(a.tilt>40f)
            assertEquals(start,other.p)
            sample(a.center,0f)
            repeat(110){d.tick(.016f,null,null,false)}
            assertFalse(d.occupied);assertTrue(a.p.y<.003f)
        }
    }
    @Test fun powerKeysDoNotShareTouchAreas(){
        for(group in listOf(PilotKey.entries.filter{it.power!=null},PilotKey.entries.filter{it.rocker},PilotKey.entries.filter{it.preset!=null})){
            for(k in group){
                val p=k.center+V(x=.009f)+k.outward*.004f
                assertEquals(listOf(k),group.filter{it.distance(p)<.02f})
            }
        }
    }
    @Test fun paperContactFollowsRealPinchThroughWristTurn(){
        for(left in listOf(false,true)){
            val d=DeskDynamics{}
            val page=d.manual
            val point=page.center+V(.03f,0f,.046f)
            fun send(p:V,roll:Float,turn:Float){
                val h=Grip(p,1f,roll,turn)
                d.tick(.016f,h.takeIf{left},h.takeUnless{left},false)
            }
            send(point,0f,0f)
            assertTrue(page.side>=0)
            for(i in 1..42){
                val target=point+V(-i*.001f,i*.005f,i*.002f)
                send(target,i*3.5f,i*1.4f)
                val contact=page.p+CupHandle.rotate(CupHandle.orientation(page),page.gripPoint)
                assertTrue((contact-target).length()<.00001f)
            }
        }
    }
    @Test fun noActionDuringApproachPressTravelIsMonotone(){
        for(k in PilotKey.entries){
            fun travel(mm:Float)=k.travel(k.center+k.outward*(mm*.001f))
            assertEquals(0f,travel(22f),.001f)
            assertTrue(travel(13f)<travel(9f))
            assertEquals(1f,travel(5f),.001f)
        }
    }
    @Test fun exitDoesNotVisitCargoAndAHandCanChangeCourse(){
        val s=SuitFlight()
        s.depart(true)
        val start=s.position
        s.cross(.35f)
        assertTrue((s.position-start).length()>.24f)
        assertTrue((s.position-s.exit).length()>1f)
        s.cross(1f);assertEquals(s.exit,s.position)
        assertFalse(s.docked);assertTrue(s.offset.length()>3f)
        val before=s.position
        s.tick(.02f,V(.14f,1.3f,-.42f),1f,false)
        repeat(20){s.tick(.02f,V(.14f-it*.009f,1.3f,-.42f),1f,false)}
        assertTrue(s.position.x>before.x+.23f)
        s.approach()
        repeat(450){s.tick(.02f,null,0f,false)}
        assertTrue(s.docked);assertTrue(s.offset.length()<.001f)
        s.depart(false);s.cross(.5f);assertNotEquals(start,s.position)
        s.cross(1f);assertEquals(start,s.position)
    }
    @Test fun forwardSpeedRespondsToThrottleAndHeadingPersists(){
        val r=RingFlight()
        repeat(180){r.advance(.02f,.8f,1f,.33f)}
        assertTrue(r.relativeSpeed>7f && r.attitude.yaw>35f && r.attitude.pitch>3f)
        val h=r.attitude.yaw
        repeat(300){r.advance(.02f,.25f,0f,0f)}
        assertTrue(r.attitude.yaw>=h && r.attitude.bank<.03f)
        assertEquals(5f,r.relativeSpeed,.03f)
    }
}
