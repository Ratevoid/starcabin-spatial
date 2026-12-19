package com.starcabin.spatial

import com.starcabin.spatial.model.PilotAnatomy
import com.starcabin.spatial.model.V
import org.junit.Assert.*
import org.junit.Test

class PilotAnatomyTest {
    private fun hand(sign:Float):MutableList<V?> {
        val h=MutableList<V?>(26){null}
        h[1]=V()
        for((i,k) in listOf(2,7,12,17,22).withIndex()) {
            val x=listOf(-.024f,-.033f,-.010f,.01f,.032f)[i]*sign
            for(j in 0..3)h[k+j]=V(x-(if(k==2).016f*j*sign else 0f),(if(k==2).021f else .085f)+j*.023f,0f)
        }
        return h
    }
    @Test fun mirrorHasNoNegativeScale() {
        for(side in listOf(true,false)) {
            val p=PilotAnatomy.solve(side,hand(if(side)1f else -1f))!!
            assertEquals(1f,p.rotation.w,.0001f)
            assertEquals(21,p.bones.size)
            assertTrue(p.scale>0f)
        }
    }
    @Test fun visibleBackWhenBothThumbsFaceInward(){
        // Hands extended with thumbs towards each other. A half turn around
        // local Y points the palm pad away from the viewer.
        for(left in listOf(true,false)){
            val palm=PilotAnatomy.solve(left,hand(if(left)-1f else 1f))!!
            assertEquals(1f,kotlin.math.abs(palm.rotation.y),.0001f)
            assertEquals(0f,palm.rotation.w,.0001f)
        }
    }
    @Test fun curlUsesTrackedPoints() {
        val h=hand(1f)
        h[9]=h[8]!!+V(0f,0f,.02f)
        h[10]=h[9]!!+V(0f,-.018f,0f)
        val p=PilotAnatomy.solve(true,h)!!
        assertEquals(.7071f,p.bones.getValue(8).q.x,.001f)
        assertEquals(0f,p.bones.getValue(9).q.w,.001f)
        assertEquals(.02f,p.bones.getValue(10).p.z*p.scale,.0001f)
    }
    @Test fun degenerateAndLostFramesAreHidden(){
        for(value in listOf(null,V(Float.NaN,0f,0f),V(88f,0f,0f))){
            val h=hand(1f);h[10]=value
            assertNull(PilotAnatomy.solve(false,h))
        }
        assertNull(PilotAnatomy.solve(false,List(26){V()}))
    }
}