package com.starcabin.spatial
import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test

class FlightOpticsTest {
    @Test fun padChecksSlopeAndClearance(){
        assertTrue(FlightPad.sample(0f,0f){x,_->.08f*x}.safe)
        assertFalse(FlightPad.sample(0f,0f){x,_->.18f*x}.safe)
        assertFalse(FlightPad.sample(0f,0f){_,z->if(z>5f).76f else 0f}.safe)
    }
    @Test fun interlockMatchesDisplay(){
        val f=FieldTrip();f.enter(Expedition.Port.EMBER)
        f.floorHeight={x,_->x*.25f}
        f.act("着陆");assertFalse(f.descending)
        f.floorHeight={_,_->0f}
        f.act("着陆");assertTrue(f.descending)
    }
    @Test fun flightPhases(){
        val v=FlightOptics()
        assertEquals(1.04f,v.exposure,.001f)
        v.step(.05f,1f,0f,0f);assertEquals(.24f,v.exposure,.001f)
        repeat(10){v.step(.05f/.58f,0f,0f,0f)};assertEquals(1.24f,v.exposure,.001f)
        v.reset();v.step(5f,0f,22000f,3600f);assertEquals(1.18f,v.exposure,.001f)
        v.reset();v.step(5f,0f,5400f,500f);assertEquals(1.2f,v.exposure,.001f)
        v.reset();assertFalse(v.visible)
    }
}
