package com.starcabin.spatial.model

import org.junit.Assert.*
import org.junit.Test

class WristCatchTest {
    private val dial=WristCatch()
    private fun point(z:Float)=V(.0384f,0f,.0174f+z)
    private fun press(){
        assertFalse(dial.sample(10,point(.026f)))
        assertFalse(dial.sample(24,point(-.002f)))
        assertEquals(.002f,dial.depth,.0001f)
        assertTrue(dial.sample(38,point(-.004f)))
        dial.toggle()
    }
    @Test fun releaseCannotTriggerAndContactMustStartAbove(){
        assertFalse(dial.sample(1,point(-.006f)))
        assertFalse(dial.sample(18,point(.003f)))
        assertFalse(dial.sample(34,point(-.006f)))
        assertFalse(dial.sample(51,point(.010f)))
        assertFalse(dial.sample(64,point(-.003f)))
        assertFalse(dial.sample(77,point(.004f)))
        assertFalse(dial.sample(90,V(0f,0f,.012f)))
        assertFalse(dial.unfolded)
    }
    @Test fun interruptedTrackingRequiresNewApproach(){
        dial.sample(12,point(.014f));dial.sample(16,null)
        assertFalse(dial.sample(19,point(-.006f)))
        dial.sample(21,point(.014f))
        assertFalse(dial.sample(241,point(-.006f)))
        assertFalse(dial.sample(241,point(-.006f)))
    }
    @Test fun lidBeforeSeamThenFullGate(){
        press()
        assertEquals(0f,dial.angle,0f)
        repeat(3){dial.advance(.1f)}
        assertTrue(dial.angle>80f);assertEquals(0f,dial.seam,0f)
        repeat(3){dial.advance(.1f)}
        assertTrue(dial.seam>0f&&dial.width<.01f)
        repeat(14){dial.advance(.1f)}
        assertEquals(1f,dial.width,.0001f)
        assertEquals(113f,dial.angle,.01f)
        assertFalse(dial.sample(2000,point(-.008f)))
        dial.sample(2015,point(.04f));dial.sample(2030,point(.04f));dial.sample(2045,point(.02f))
        assertTrue(dial.sample(2060,point(-.005f)))
        dial.toggle()
        repeat(8){dial.advance(.11f)}
        assertFalse(dial.unfolded)
    }
}
