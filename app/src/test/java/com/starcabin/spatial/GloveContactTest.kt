package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GloveContactTest {
    // A real PICO emulator sample relative to its reported pinch, in mm.
    private val recorded=listOf(
        V(50.000f,-55.000f,15.000f),
        V(50.000f,-110.000f,25.000f),
        V(20.000f,-73.000f,15.000f),
        V(0.000f,-50.000f,10.000f),
        V(-7.000f,-23.000f,5.000f),
        V(0.000f,0.000f,0.000f),
        V(22.000f,-59.000f,15.000f),
        V(18.000f,-23.000f,15.000f),
        V(10.000f,-2.000f,10.000f),
        V(5.000f,5.000f,5.000f),
        V(0.000f,0.000f,0.000f),
        V(44.000f,-57.000f,15.000f),
        V(44.000f,-19.000f,15.000f),
        V(44.000f,2.000f,29.000f),
        V(44.000f,-5.000f,49.000f),
        V(44.000f,-21.000f,60.000f),
        V(66.000f,-59.000f,15.000f),
        V(69.000f,-21.000f,15.000f),
        V(72.000f,-1.000f,30.000f),
        V(74.000f,-8.000f,50.000f),
        V(76.000f,-24.000f,60.000f),
        V(86.000f,-63.000f,15.000f),
        V(92.000f,-27.000f,15.000f),
        V(98.000f,-8.000f,29.000f),
        V(102.000f,-15.000f,47.000f),
        V(106.000f,-29.000f,56.000f)
    )
    private val roots=intArrayOf(1,2,7,12,17,22)
    private fun measured(side:Int,p:V,rotation:PilotAnatomy.Rotation=CupHandle.yaw(0f))=recorded.map {
        p+CupHandle.rotate(rotation,V(if(side==0)-it.x else it.x,it.y,it.z)*.001f)
    }
    private fun locked(src:List<V>,p:PilotAnatomy.Pose) {
        assertEquals(src[1],p.wrist)
        for(k in roots)assertTrue("palm joint $k", (src[k]-GloveContact.point(p,k)).length()<.000001f)
    }

    @Test fun pinchSeparatesWithNoPalmTranslationOrStaleWrist() {
        for(side in 0..1)for(i in -6..6){
            val x=V(i*.016f,.1f+i*.006f,-.33f)
            val raw=measured(side,x,CupHandle.yaw(i*19f))
            val p=GloveContact.fit(side,raw,null)!!.pose
            locked(raw,p)
            val a=GloveContact.point(p,5);val b=GloveContact.point(p,10)
            assertTrue((a-b).length()>.019f)
            assertTrue(((a+b)*.5f-x).length()<.000001f)
            assertNull(GloveContact.fit(side,MutableList<V?>(26){null},null))
        }
    }
    @Test fun movingPinchFollowsWithoutChangingAnyPalmAnchor() {
        for(side in 0..1){
            val cup=DeskDynamics{}.mug
            val x=CupHandle.index(cup)
            val raw=measured(side,x)
            cup.side=side;cup.hold=Grip(x,1f,wrist=raw[1]);cup.age=.32f
            for(i in 1..20){
                val offset=V(.014f*i,.155f+.003f*i,-.009f*i)
                val h=Grip(x+offset,.96f,4f*i,i*2f,wrist=raw[1]+offset)
                CupHandle.follow(cup,h,.016f)
                val m=CupHandle.frame(cup,V(),0f)
                assertTrue(m.precision)
                val hit=m.center+CupHandle.rotate(m.rotation,CupHandle.anchor(side,true))
                assertTrue((hit-h.pos).length()<.000001f)
                val points=measured(side,h.pos,CupHandle.yaw(i*2f))
                val fit=GloveContact.fit(side,points,m)!!
                assertTrue(fit.contact>.99f)
                locked(points,fit.pose)
                for(k in intArrayOf(13,14,15,18,19,20,23,24,25))
                    assertTrue((GloveContact.point(fit.pose,k)-points[k]).length()<.000001f)
            }
        }
    }
    @Test fun opposedGripAndReleaseDoNotReplaceTheWristOrPalm() {
        for(side in 0..1) {
            val m=CupHandle.Frame(V(),CupHandle.yaw(27f),side,.84f)
            for(i in 0..12){
                val raw=m.nodes(i/12f).map{(it?:V())+V(.009f,.009f,.004f)}
                locked(raw,GloveContact.fit(side,raw,m)!!.pose)
                locked(raw,GloveContact.fit(side,raw,null)!!.pose)
            }
        }
    }
    @Test fun duplicatesCannotDriveTwoHandsWhenPalmsCoincide() {
        val a=measured(0,V())
        fun same(b:List<V>)=GloveContact.duplicate(a,b){p,q->(p-q).length()}
        assertTrue(same(a.map{it+V(x=.001f)}))
        assertFalse(same(measured(1,V())))
        assertFalse(same(a.map{it+V(y=.004f)}))
    }
    @Test fun compositorHandoffNeverDrawsOverTheSystemLayer() {
        val layers=HandLayers()
        repeat(4){assertFalse(layers.frame(true){false})}
        assertFalse(layers.frame(false){true})
        assertFalse(layers.frame(true){it})
        assertTrue(layers.frame(true){fail("unnecessary second switch");false})
        repeat(2){assertFalse(layers.frame(false){false})}
        assertFalse(layers.frame(false){!it})
        assertFalse(layers.frame(true){false})
    }
    @Test fun exportMeasuredContactFromRendererForSkinTest() {
        val dir=File("build/reports/live-handle").apply{mkdirs()}
        for(side in 0..1)for(step in 0..8) {
            val m=CupHandle.Frame(V(),CupHandle.yaw(if(side==1)-14f else -166f),side,step/8f,true)
            val pinch=CupHandle.rotate(m.rotation,CupHandle.anchor(side,true))
            val raw=measured(side,pinch)
            val fit=GloveContact.fit(side,raw,m)!!
            val pose=fit.pose
            locked(raw,pose)
            val inverse=CupHandle.yaw(if(side==1)14f else 166f)
            File(dir,"load${side}_${step}.tsv").printWriter().use { out ->
                for(k in PilotAnatomy.anchors) {
                    val bone=pose.bones.getValue(k)
                    val v=bone.size
                    val axes=listOf(V(v.x,0f,0f),V(0f,v.y,0f),V(0f,0f,v.z)).map {
                        CupHandle.rotate(inverse,CupHandle.rotate(pose.rotation,CupHandle.rotate(bone.q,it)*pose.scale))
                    }
                    val point=CupHandle.rotate(inverse,GloveContact.point(pose,k))
                    out.println(k.toString()+"\t"+(listOf(point)+axes).flatMap{listOf(it.x,it.y,it.z)}.joinToString("\t"))
                }
            }
        }
    }
}
