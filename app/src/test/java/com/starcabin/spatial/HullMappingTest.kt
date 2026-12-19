package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test

class HullMappingTest {
    private fun scan()=RoomProjection(V(0f,.45f,.59f),0f,V(.064f,0f,.09f),true)
    @Test fun opposingWallsAndCeilingUseDifferentCharts(){
        val h=scan()
        for(x in listOf(-2f,2f)){
            h.face(V(x,.05f,.14f),V(x,.47f,.15f),V(x,.25f,.31f),"WALL")
        }
        h.face(V(.16f,.12f,2f),V(.21f,.49f,2f),V(.31f,.21f,2f),"WALL")
        h.face(V(.12f,1f,.14f),V(.42f,1f,.09f),V(.27f,1f,.38f),"CEILING")
        h.fitHull()
        assertEquals(setOf(Layer.STARBOARD,Layer.PORT,Layer.VAULT,Layer.AFT),h.slices.keys.map{it.layer}.toSet())
        h.slices.values.flatten().forEach{assertTrue(it.u in 0f..1f && it.v in 0f..1f)}
    }
    @Test fun wideRoomNeverWrapsOrMoves(){
        val h=scan()
        for(z in -8..7){
            val a=V(-3f,-.4f,z.toFloat()); val b=V(-3f,.91f,z.toFloat())
            h.face(a,b,a+V(z=1f),"WALL")
        }
        val before=h.slices.values.flatten().map{it.p}
        h.fitHull()
        val after=h.slices.values.flatten()
        assertEquals(before,after.map{it.p})
        assertTrue(after.all{it.u in .001f.. .999f && it.v in .001f.. .999f})
        assertTrue(after.groupBy{it.p.z}.values.all{it.map{q->q.u}.distinct().size==1})
        assertTrue(after.minOf{it.u}<.01f && after.maxOf{it.u}>.99f)
    }
}
