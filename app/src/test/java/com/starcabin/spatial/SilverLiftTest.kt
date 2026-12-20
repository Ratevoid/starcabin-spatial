package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test

class SilverLiftTest {
    private val lift = SilverLift()
    @Test fun smoothLiftAndRelease() {
        assertFalse(lift.sample(10,V(y=-.095f)))
        assertFalse(lift.sample(80,V(y=-.05f)))
        assertTrue(lift.sample(150,V(y=.005f)))
        assertFalse(lift.sample(160,V()))
    }
    @Test fun lostOrRemoteHandsDoNotComplete() {
        for (gap in listOf(null,V(x=.2f),V(z=.2f))) {
            lift.reset()
            assertFalse(lift.sample(0,V(y=-.095f)))
            assertFalse(lift.sample(60,gap))
            assertFalse(lift.sample(120,V()))
        }
        assertFalse(lift.sample(200,V(y=-.08f)))
        assertFalse(lift.sample(340,V()))
    }
}
