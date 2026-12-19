package com.starcabin.spatial.model
import org.junit.Test
import org.junit.Assert.*
class DeckWindowsTest {
    private val w=DeckWindows().apply{arrange(V())}
    private val grip=V(0f,-.248f,-.54f)
    private fun hand(p:V?,value:Float,mask:Int=7){
        w.step(listOf(null,p),floatArrayOf(0f,value),true,false,false,mask)
    }
    @Test fun releaseAndPark(){
        hand(grip,0f);hand(grip,1f);assertEquals(1,w.slot)
        hand(grip+V(.05f,.07f,.11f),.8f)
        val at=w.places[1];assertEquals(.05f,at.x,.001f);assertEquals(-.43f,at.z,.001f)
        hand(null,0f);assertFalse(w.occupied);assertEquals(at,w.places[1])
        val side=w.places[0];w.clearLane();assertEquals(side,w.places[0]);assertTrue(w.places[1].x>.30f)
    }
    @Test fun hiddenAndMiss(){
        hand(grip,0f);hand(grip,1f,5);assertFalse(w.occupied)
        hand(grip,0f);hand(V(0f,0f,-.55f),1f);assertFalse(w.occupied)
    }
    @Test fun remotePinchAndLostTracking(){
        hand(grip,0f);hand(grip*.56f,1f);assertTrue(w.occupied)
        hand(grip*.56f+V(.05f,0f,0f),1f);assertTrue(w.places[1].x>.08f)
        hand(null,1f);assertFalse(w.occupied)
    }
    @Test fun scaleTwistRelease(){
        fun pair(x:Float,z:Float,v:Float)=w.step(listOf(V(-x,0f,-.5f),V(x,0f,-.5f+z)),floatArrayOf(v,v),false,true,false)
        pair(.1f,0f,1f);pair(.2f,.1f,1f);assertEquals(1.55f,w.chartScale,.001f)
        assertTrue(w.chartYaw>10f);pair(.1f,0f,.1f);assertFalse(w.occupied);assertEquals(1.55f,w.chartScale,.001f)
    }
}
