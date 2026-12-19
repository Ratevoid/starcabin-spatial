package com.starcabin.spatial

import com.starcabin.spatial.model.RescueFlight
import com.starcabin.spatial.model.RescueFlight.Leg
import org.junit.Assert.*
import org.junit.Test

class RescueFlightTest {
    @Test fun rescue(){
        for(hz in listOf(8,16,30,60,90)){
            val r=RescueFlight()
            fun advance(s:Int,door:Boolean=false){repeat(s*hz){r.tick(1f/hz,door)}}
            fun expect(leg:Leg){assertEquals(leg,r.leg)}
            advance(9,true);expect(Leg.CALL)
            r.act();advance(8);expect(Leg.SIGNAL)
            r.act();advance(7);expect(Leg.ORBIT)
            r.act();advance(8);expect(Leg.LANDED)
            r.act();advance(6);expect(Leg.BEACON)
            assertEquals(1f,r.distance,0f)
            r.act();advance(4);expect(Leg.WATCH)
            r.act();advance(1);expect(Leg.WATCH)
            advance(1,true);expect(Leg.DOOR);advance(1);expect(Leg.WATCH)
            advance(1,true);r.act();r.act();expect(Leg.CARRY)
            advance(2);r.act();advance(2);assertTrue(r.distance in .1f.. .8f)
            advance(4);expect(Leg.DOCK);assertEquals(0f,r.distance,0f)
            r.act();advance(4);expect(Leg.ONLINE);r.act();expect(Leg.FREE)
        }
    }
}