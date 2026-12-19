package com.starcabin.spatial

import com.starcabin.spatial.model.*
import java.io.File
import org.junit.Test
import org.junit.Assert.*

/** Frame dump for the offline GLB inspection tool, driven by the same
 * terrain, flight, growth and pulse simulation as the headset. */
class FrostReplayTest {
    @Test fun releaseBetweenExistingFlowersAndSendWave(){
        val c=ReverseSnow()
        val eye=V(0f,1.5f,0f)
        val path=File("build/reports/ice-poses.csv")
        path.parentFile.mkdirs()
        val frames=StringBuilder()
        var k=0
        var showing=false
        var started=0
        val first=mutableMapOf<Int,Int>()
        fun tick(p:V?=null,closed:Boolean=false){
            val a=V(if(closed).006f else .034f)
            val h=p?.let{CourtHand(it-a,it+a,if(closed).9f else .03f)}
            c.tick(1f/72,1000L*k/72,Frame(POLE),0.0,eye,V(-5f),null,h)
            if(showing){
                c.flowers.forEachIndexed{i,f->if(f.pulse>.9f)first.putIfAbsent(i,k)}
                if((k-started)%3==0){
                    val snow=c.flakes[0]
                    frames.append(listOf(snow.x,snow.y,snow.z,if(c.flying)c.size else 0f).joinToString(","))
                    for(f in c.flowers){
                        frames.append(",")
                        frames.append(listOf(f.local.x,f.local.y,f.local.z,f.growth,f.height,f.width,f.turn,f.pulse).joinToString(","))
                    }
                    frames.appendLine()
                }
            }
            k++
        }
        for(x in listOf(-2.2f,-1.1f,1.1f,2.2f,0f)){
            val f=Frame(POLE).move(x.toDouble(),0.0)
            val p=V(0f,1.32f,-.5f)
            if(x!=0f){
                val off=V(x)
                repeat(210){tick(p+off)}
                tick(p+off,true);assertTrue(c.held)
                tick(p+off)
                repeat(270){tick()}
                assertTrue(f.n.arc(c.flowers.last().root.unit())<.52)
            }else{
                repeat(200){tick(p)}
                tick(p,true);assertTrue(c.held)
                started=k;showing=true
                tick(p)
                repeat(246){tick()}
                assertEquals(5,c.flowers.size)
                val heart=c.flowers.last().heart
                repeat(40){tick(heart)}
                repeat(145){tick()}
            }
        }
        assertEquals(5,first.size)
        assertTrue(first.getValue(4)<first.getValue(1)&&first.getValue(1)<first.getValue(0))
        assertEquals(first.getValue(1),first.getValue(2))
        assertEquals(first.getValue(0),first.getValue(3))
        path.writeText(frames.toString())
    }
}
