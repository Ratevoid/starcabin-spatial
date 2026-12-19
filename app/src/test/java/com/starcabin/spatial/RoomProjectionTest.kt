package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RoomProjectionTest {
    @Test fun preservePassagesAndPeople(){
        val projection=RoomProjection(V(),0f,V())
        for(tag in listOf("HUMAN","DOOR","OPENING","STAIRWAY")){
            projection.face(V(-.1f,0f,-1f),V(.1f,0f,-1f),V(.1f,.12f,-1f),tag)
        }
        assertEquals(0,projection.triangles)
        assertEquals(Layer.DECK,projection.layer("FLOOR",V(y=-1.65f),1f))
        assertEquals(Layer.LAND,projection.layer("TABLE",V(z=-.65f),1f))
        assertEquals(Layer.LAND,projection.layer("CHAIR",V(z=-3f),.0f))
        assertEquals(Layer.SKY,projection.layer("CEILING",V(y=1f),1f))
        assertEquals(Layer.SKY,projection.layer("WALL",V(z=-2f),0f))
    }

    @Test fun subdivideOnlyTheInputSurface(){
        val p=RoomProjection(V(y=1.6f),0f,V(y=1.2f))
        p.face(V(-1f,0f,-2f),V(1f,0f,-2f),V(0f,2f,-2f),"WALL")
        assertTrue(p.slices.keys.distinct().size>1)
        var area=0f
        for(s in p.slices.values)for((a,b,c) in s.chunked(3)){
            assertEquals(-2f,a.p.z,.00001f)
            val u=b.p-a.p
            val v=c.p-a.p
            area+=abs(u.x*v.y-u.y*v.x)/2
        }
        assertEquals(2f,area,.0001f)
    }

    @Test fun seamCrossingCannotStretchTheSky(){
        val p=RoomProjection(V(),0f,V())
        p.face(V(-.05f,0f,3f),V(.06f,0f,3f),V(0f,.1f,3f),"WALL")
        val u=p.slices.values.single().map{it.u}
        assertTrue(u.max()-u.min()<.012f)
    }
    @Test fun anchorsWithMissingOrInvalidTriangles(){
        val p=RoomProjection(V(),0f,V())
        p.face(V(),V(),V(),"WALL")
        p.face(V(z=-2f),V(z=-2f),V(z=-2f),"WALL")
        p.face(V(z=-2f),V(z=-1f),V(x=Float.NaN),"WALL")
        assertEquals(0,p.triangles)
    }
    @Test fun reversibleLightWave(){
        val w=RoomWave()
        repeat(12){w.advance(.11f,true)}
        assertEquals(1f,w.coverage(0,10),0f)
        assertEquals(0f,w.coverage(10,10),0f)
        val t=w.amount
        w.advance(.08f,false)
        assertTrue(w.amount<t)
        repeat(40){w.advance(.09f,true)}
        assertEquals(1f,w.coverage(15,15),0f)
        repeat(40){w.advance(.09f,false)}
        assertEquals(0f,w.coverage(0,15),0f)
    }
    @Test fun approachHoldSeparateBeforeRetrigger(){
        val w=WristSwitch()
        var hits=0
        fun pass(t:Long,dist:Float?) {if(w.sample(t,dist,true))hits++}
        for(i in 0L..10L)pass(i*100,.02f)
        assertEquals(0,hits)
        for(i in 11L..14L)pass(i*100,.22f)
        for(i in 15L..37L)pass(i*100,.02f)
        assertEquals(1,hits)
        for(i in 38L..43L)pass(i*100,.20f)
        for(i in 44L..50L)pass(i*100,.04f)
        assertEquals(2,hits)
    }
    @Test fun lostTrackingOrHeldPropCannotSwitch(){
        val w=WristSwitch()
        for(i in 0L..4L)w.sample(i*100,.28f,true)
        assertFalse(w.sample(500L,.01f,true))
        assertFalse(w.sample(600L,null,true))
        for(i in 7L..14L)assertFalse(w.sample(i*100,.01f,true))
        for(i in 15L..19L)w.sample(i*100,.28f,true)
        for(i in 20L..28L)assertFalse(w.sample(i*100,.01f,false))
        assertFalse(w.sample(4000L,.01f,true))
    }
    @Test fun slowFrameDoesNotCompleteAHold() {
        val w=WristSwitch()
        for(i in 0L..4L)w.sample(i*100,.30f,true)
        assertFalse(w.sample(510L,.04f,true))
        assertFalse(w.sample(1010L,.04f,true))
        assertFalse(w.sample(1180L,.04f,true))
        assertTrue(w.sample(1330L,.04f,true))
        assertFalse(w.sample(1500L,.04f,true))
    }
}
