package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RefitTest {
    private val eye=V(0f,.44f,.59f)
    private fun hull(angle:Float=0f)=RoomProjection(eye,angle,V(.064f,0f,.09f),true)
    @Test fun frontGlassIsClearAndAftStaysSolid(){
        for(z in listOf(-1.11f,-2.3f,2.3f)){
            val h=hull()
            h.face(V(-.35f,.35f,z),V(.35f,.29f,z),V(.16f,.76f,z),"WALL")
            assertEquals(z>0,h.triangles>0)
        }
    }
    @Test fun clippedWallsKeepTheirPlane(){
        val h=hull()
        h.face(V(-2.5f,-.2f,-1.56f),V(-.1f,.65f,-1.56f),V(-1.7f,1.22f,-1.56f),"WALL")
        assertTrue(h.triangles>0)
        h.slices.values.flatten().forEach{
            assertEquals(-1.56f,it.p.z,.000001f)
            assertTrue(it.p.x<=-1.677f || it.p.y<=.032f)
        }
    }
    @Test fun noReshapingOfFurniture(){
        for(tag in listOf("SOFA","BED","CHAIR","TABLE","CABINET","CEILING","FLOOR")){
            val h=hull()
            val tri=listOf(V(.02f,.17f,-.83f),V(.08f,.19f,-.77f),V(.11f,.19f,-.82f))
            h.face(tri[0],tri[1],tri[2],tag)
            val t=h.slices.values.flatten()
            assertEquals(tri,t.map{it.p})
            val b=CabinSurface.basis(t[0],t[1],t[2],eye)
            assertEquals(1f,b.tangent.length(),.0001f)
            assertEquals(1f,b.normal.length(),.0001f)
            val n=b.normal;val u=b.tangent
            assertTrue(abs(n.x*u.x+n.y*u.y+n.z*u.z)<.0001f)
        }
    }
}
