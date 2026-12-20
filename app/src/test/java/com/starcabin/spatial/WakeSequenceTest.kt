package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test

class WakeSequenceTest {
    private fun tip(y:Float)=V(WakeSequence.X,y,WakeSequence.Z)
    private fun ready()=WakeSequence().apply { repeat(160){advance(.05f,null,null,false)} }

    @Test fun noAutomaticLaunchOrSideSweep(){
        val w=ready()
        repeat(200){w.advance(.1f,tip(.026f),null,true)}
        assertTrue(w.waiting)
        w.advance(.016f,null,tip(.08f),true)
        w.advance(.016f,tip(.03f),null,true)
        w.advance(.016f,null,tip(.03f),true)
        assertTrue(w.waiting)
    }

    @Test fun analogTravelAndDropout(){
        val w=ready()
        w.advance(.016f,tip(.054f),null,true)
        w.advance(.016f,tip(.035f),null,true)
        assertEquals(.5f,w.depth,.001f)
        w.advance(.016f,null,null,true)
        assertEquals(0f,w.depth,0f)
        w.advance(.016f,tip(.054f),null,true)
        w.advance(.016f,tip(.031f),null,true)
        assertFalse(w.waiting)
        assertEquals(1f,w.depth,0f)
    }

    @Test fun controllerTapAndDelayedSky(){
        val w=ready()
        w.tap()
        w.advance(.065f,null,null,false)
        assertTrue(w.waiting && w.depth>0f)
        repeat(600){w.advance(.062f,null,null,false)}
        assertEquals(0f,w.open,0f)
        assertFalse(w.waiting)
        repeat(200){w.advance(.062f,null,null,true)}
        assertTrue(w.finished)
        assertEquals(0f,w.lift,0f)
        repeat(3){assertEquals(1.96f,w.leaf(it),.001f)}
    }

    @Test fun keepUnclassifiedGeometryClear(){
        val room=RoomProjection(V(),0f,V(),true)
        for(t in listOf("HUMAN","DOOR","UNKNOWN","PLANT","OPENING","STAIRWAY","VIRTUAL_WALL"))assertNull(room.layer(t,V(),1f))
        for(t in listOf("SOFA","BED","CHAIR"))assertEquals(Layer.LAND,room.layer(t,V(),1f))
        assertEquals(Layer.DECK,room.layer("TABLE",V(),1f))
        assertEquals(Layer.FLOOR,room.layer("FLOOR",V(),1f))
        assertEquals(Layer.VAULT,room.layer("CEILING",V(),1f))
        assertEquals(Layer.WALL,room.layer("WALL",V(),0f))
    }
}
