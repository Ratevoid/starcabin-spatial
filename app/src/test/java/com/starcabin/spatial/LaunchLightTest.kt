package com.starcabin.spatial

import org.junit.Test
import org.junit.Assert.*
import com.starcabin.spatial.model.*

class LaunchLightTest {
    @Test fun altitudeAndTime(){
        val l=LaunchLight()
        l.frame(.08f,2);assertEquals(.24f,l.stars,.0001f);assertEquals(.44f,l.sun,.0001f)
        l.frame(.08f,0);assertEquals(0f,l.stars,0f);assertEquals(.78f,l.fill,.0001f)
        l.frame(85f,1);assertEquals(1f,l.stars,0f);assertEquals(.44f,l.fill,.0001f);assertEquals(-1,l.tint)
    }
    @Test fun rescueActionsMatchReachablePhases(){
        val r=RescueFlight()
        fun advance(n:Int){repeat(n){r.tick(.5f,false)}}
        advance(1);r.act()
        assertNull(r.panelAction)
        advance(13);assertEquals("跟随坐标跃迁",r.panelAction)
        r.act();advance(11);assertEquals("辅助降落",r.panelAction)
        r.act();advance(13);assertEquals("下船探索",r.panelAction)
        r.act();advance(10);assertEquals(RescueFlight.Leg.BEACON,r.leg)
        assertNull(r.panelAction)
        r.act();advance(6);assertEquals(RescueFlight.Leg.WATCH,r.leg)
        assertNull(r.panelAction)
        r.tick(.5f,true);assertNull(r.panelAction)
    }
    @Test fun diagonalStickAndPartialThrottle(){
        val g=CockpitGrip()
        g.sample(.016f,1f,0f,0f,0f,false)
        g.sample(.016f,1f,.0425f,-.085f,0f,false)
        assertEquals(.5f,g.steer,.0001f)
        assertEquals(-1f,g.tilt,.0001f)
        g.trackingLost()
        assertEquals(0f,g.steer,0f)
        assertEquals(0f,g.tilt,0f)
        g.release()
        g.sample(.016f,1f,0f,0f,0f,true)
        g.sample(.016f,1f,0f,0f,-.0702f,true)
        assertEquals(.5f,g.travel,.0001f)
    }
    @Test fun gripAcquisitionAndRelease(){
        val g=CockpitGrip()
        fun drag(z:Float,s:Float=1f)=g.sample(.13f,s,0f,0f,z,true)
        assertNull(drag(.25f));assertNull(drag(.07f));assertFalse(g.held)
        drag(0f,0f);drag(0f);assertTrue(g.held)
        assertEquals("推进",drag(-.05f));assertEquals("制动",drag(.06f))
        assertNull(drag(Float.NaN));assertFalse(g.held)
    }
    @Test fun stickDeadZone(){
        val g=CockpitGrip()
        fun sample(x:Float,y:Float)=g.sample(.13f,.9f,x,y,0f,false)
        assertNull(sample(0f,0f));assertNull(sample(.02f,.01f))
        assertEquals("向左",sample(-.08f,0f));assertEquals("上升",sample(-.03f,.07f))
    }

    @Test fun gripCannotReattachWhilePinched(){
        val g=CockpitGrip()
        fun move(z:Float,s:Float=1f)=g.sample(.13f,s,0f,0f,z,true)
        move(0f);assertTrue(g.held)
        g.trackingLost()
        move(0f);assertFalse(g.held)
        move(0f,0f);move(0f);assertTrue(g.held)
        assertNull(move(-.45f));assertFalse(g.held)
        move(.03f);assertFalse(g.held)
        move(0f,0f);move(0f);assertEquals("推进",move(-.07f))
    }

    @Test fun radioCuesSurviveSlowFramesAndBusySpeech(){
        val ascent=EarthAscent().apply{power=1f}
        repeat(50){assertNull(ascent.step(.5f,true))}
        assertTrue(ascent.orbit)
        assertEquals("earthClimb",ascent.step(.1f))
        repeat(10){assertNull(ascent.step(.5f,true))}
        assertEquals("earthOrbit",ascent.step(.1f))
        assertNull(ascent.step(.1f))
    }

    @Test fun relayWaitsForTheEndOfApproachSpeech(){
        val rescue=RescueFlight()
        rescue.tick(.5f,false)
        rescue.act()
        repeat(8){rescue.tick(1f,false,true)}
        assertEquals(RescueFlight.Leg.APPROACH,rescue.leg)
        assertTrue(rescue.seconds>=6f)
        rescue.tick(.016f,false,false)
        assertEquals(RescueFlight.Leg.SIGNAL,rescue.leg)
    }

    @Test fun stalledFramesPreserveFlightTiming(){
        val slow=EarthAscent().apply{power=1f}
        val fast=EarthAscent().apply{power=1f}
        val cues=mutableListOf<String>()
        repeat(40){slow.step(.5f)?.let(cues::add);repeat(30){fast.step(1f/60f)}}
        assertEquals(fast.height,slow.height,.01f)
        assertEquals(listOf("earthClimb","earthOrbit"),cues)
        val wake=WakeSequence()
        repeat(6){wake.advance(.5f,null,null,false)}
        wake.tap();wake.advance(.5f,null,null,false)
        repeat(20){wake.advance(.5f,null,null,false)}
        assertEquals(2.44f,wake.time,.001f)
        repeat(18){wake.advance(.5f,null,null,true)}
        assertTrue(wake.finished)
    }
}
