package com.starcabin.spatial

import com.starcabin.spatial.model.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CupHandleTest {
    private fun at(side:Int)=CupHandle.Frame(V(), CupHandle.yaw(0f),side)
    private fun point(p:PilotAnatomy.Pose,k:Int):V =
        p.wrist+CupHandle.rotate(p.rotation,p.bones.getValue(k).p*p.scale)

    @Test fun twoFingersPassThroughTheOpening() {
        for (side in 0..1){
            val nodes=at(side).nodes(0f)
            val pose=PilotAnatomy.solve(side==0,nodes,true)!!
            for (k in listOf(10,15)){
                val q=point(pose,k)
                assertTrue(q.x in .051f.. .065f)
                assertTrue(q.y in .049f.. .075f)
                assertTrue((q.z-.001278f)*(side*2-1)>0f)
                assertTrue((point(pose,k-1).z-.001278f)*(side*2-1)<0f)
            }
            assertTrue(point(pose,5).y>.099f)
            assertTrue(point(pose,20).y<.026f)
            assertTrue(point(pose,25).y<point(pose,20).y)
            for(k in PilotAnatomy.anchors)assertEquals(0f,(point(pose,k)-nodes[k]!!).length(),.00001f)
        }
    }
    @Test fun rotatedDeskAndTiltedCupStayRegistered() {
        val mug=DeskDynamics{}.mug
        mug.side=1
        mug.yaw=37f;mug.roll=19f;mug.tilt=-18f
        val table=V(.09f,1.12f,-.51f)
        val p=CupHandle.frame(mug,table,-25f).nodes(0f)
        val b=PilotAnatomy.solve(false,p,true)!!
        for(k in PilotAnatomy.anchors){
            val local=at(1).nodes(0f)[k]!!
            val after=table+CupHandle.rotate(CupHandle.yaw(-25f),mug.p+CupHandle.rotate(CupHandle.orientation(mug),local))
            assertTrue((point(b,k)-after).length()<.00001f)
        }
    }
    @Test fun handlePickupAndReturnDoNotPullCupIntoPalm(){
        val d=DeskDynamics{}
        val base=d.mug.p
        val h=Grip(CupHandle.index(d.mug),1f)
        repeat(12){d.tick(.016f,null,h,true)}
        assertEquals(1,d.mug.side)
        assertEquals(0f,(base-d.mug.p).length(),.0001f)
        val lift=h.copy(pos=h.pos+V(-.062f,.25f,.08f),roll=-29f,turn=44f)
        repeat(32){d.tick(.016f,null,lift,true)}
        assertTrue((CupHandle.index(d.mug)-lift.pos).length()<.002f)
        repeat(35){d.tick(.016f,null,h,true)}
        d.tick(.016f,null,h.copy(amount=0f),true)
        assertEquals(-1,d.mug.side)
        assertTrue((base-d.mug.p).length()<.001f)
    }
    @Test fun lostTrackingAndReleaseDoNotLeaveAPosedHand() {
        val real=PilotAnatomy.solve(false,at(1).copy(center=V(.13f,0f,.22f)).nodes(1f))!!
        val mix=CupHandle.Transition()
        repeat(15){mix.apply(false,real,at(1),.016f)}
        assertTrue(mix.active)
        val mid=mix.apply(false,real,null,.033f)
        assertTrue(point(mid,10).z<0f)
        repeat(14){mix.apply(false,real,null,.016f)}
        assertFalse(mix.active)
        assertSame(real,mix.apply(false,real,null,.016f))
        mix.apply(false,real,at(1),.016f)
        mix.clear()
        assertSame(real,mix.apply(false,real,null,.016f))
    }
    @Test fun leftHandHasAnIndependentSocketAndKeepsTheRadioFree() {
        val d=DeskDynamics{}
        val mug=Grip(d.mug.center,1f)
        val radio=Grip(d.radio.center,1f)
        repeat(35){d.tick(.016f,mug,radio,true)}
        assertEquals(0,d.mug.side);assertEquals(1,d.radio.side)
        assertTrue(CupHandle.index(d.mug).x<d.mug.p.x)
        repeat(25){d.tick(.016f,null,radio,true)}
        assertEquals(-1,d.mug.side);assertEquals(1,d.radio.side)
    }
    @Test fun aShortTrackingGapDoesNotEraseAnObjectBearingHand() {
        val d=DeskDynamics{}
        val grip=Grip(d.mug.center,1f)
        repeat(12){d.tick(.016f,null,grip,true)}
        val cache=PilotAnatomy.HeldPose()
        val p=PilotAnatomy.solve(false,at(1).nodes(0f),true)!!
        fun current()=d.items.firstOrNull{it.live && it.side==1}
        assertSame(d.mug,current())
        assertNull(cache.select(null,current(),1000,1000))
        assertSame(p,cache.select(p,current(),1000,1010))
        repeat(2){d.tick(.085f,null,null,true)}
        assertSame(p,cache.select(null,current(),1270,1370))
        assertNull(cache.select(null,current(),1520,1526))
        assertSame(p,cache.select(p,current(),1600,1600))
        assertNull(cache.select(null,d.radio,1616,1616))
        assertSame(p,cache.select(p,current(),1620,1620))
        d.tick(.085f,null,null,true)
        assertNull(current())
        assertNull(cache.select(null,current(),1650,1650))
        assertNull(cache.select(null,d.mug,1670,1670))
    }
    @Test fun delayedCameraFramePreservesDrawnGripButCannotCommitADrop() {
        val events=mutableListOf<String>()
        val d=DeskDynamics{events+=it}
        val continuity=PilotAnatomy.ContactContinuity(1)
        val cache=PilotAnatomy.HeldPose()
        val h=Grip(d.mug.center,1f)
        repeat(15){d.tick(.016f,null,h,true)}
        val p=at(1).pose(0f)!!
        assertSame(p,cache.select(p,d.mug,1000,1000))
        assertFalse(continuity.update(d.mug,true,.016f))
        // Reproduce the >525 ms stall recorded during the downward stroke.
        repeat(2) {
            d.tick(.085f,null,null,true)
            assertNull(cache.select(null,d.mug,1000,1630L+it*137L))
            assertTrue(continuity.update(d.mug,false,.085f))
        }
        d.tick(.085f,null,null,true)
        assertFalse(continuity.update(d.mug,false,.085f))
        assertEquals(-1,d.mug.side)
        assertTrue("CANCEL_Mug" in events)
        assertFalse("DROP_Mug" in events)
    }
    @Test fun visualContinuityRequiresTheSamePinchAndCannotBeRenewedWithoutInput() {
        val d=DeskDynamics{}
        for(side in 0..1){
            val c=PilotAnatomy.ContactContinuity(side)
            val m=d.mug
            m.side=side
            assertFalse(c.update(m,false,.01f))
            assertFalse(c.update(m,true,.01f))
            assertTrue(c.update(m,false,.07f))
            // A new grab can have exactly the same coordinates.
            m.hold=m.hold.copy()
            assertFalse(c.update(m,false,.01f))
            c.update(m,true,.016f)
            m.side=1-side
            assertFalse(c.update(m,false,.01f))
            m.side=side
            c.update(m,true,.016f)
            assertTrue(c.update(m,false,.08f))
            assertTrue(c.update(m,false,.08f))
            assertFalse(c.update(m,false,.085f))
            assertFalse(c.update(m,false,.001f))
            c.update(m,true,.016f)
            assertFalse(c.update(null,false,.016f))
            assertFalse(c.update(m,false,.016f))
        }
    }
    @Test fun weightTransfersOnlyOnLiftAndEasesWhenSetDown() {
        val d=DeskDynamics{}
        val h=Grip(d.mug.center,1f)
        repeat(20){d.tick(.016f,null,h,true)}
        assertEquals(0f,d.mug.bearing,.0001f)
        val raised=h.copy(pos=h.pos+V(y=.14f))
        repeat(40){d.tick(.016f,null,raised,true)}
        val loaded=d.mug.bearing
        assertTrue(loaded in .7f..1f)
        assertTrue(d.mug.roll in 2f..4f)
        repeat(40){d.tick(.016f,null,raised.copy(amount=.48f),true)}
        assertTrue(d.mug.bearing<loaded-.16f)
        repeat(40){d.tick(.016f,null,h,true)}
        assertEquals(0f,d.mug.bearing,.00001f)
        assertEquals(0f,d.mug.roll,.00001f)
        assertEquals(1,d.mug.side)
    }
    @Test fun twoHandsMirrorThePadCompressionAndClearTheLoop() {
        for(step in 0..8){
            val w=step/8f
            val a=at(1).copy(weight=w).pose(0f)!!
            val b=at(0).copy(weight=w).pose(0f)!!
            for(k in PilotAnatomy.anchors) {
                val q=point(a,k);val m=point(b,k)
                assertEquals(q.x,m.x,.000001f)
                assertEquals(q.y,m.y,.000001f)
                assertEquals(.002556f,q.z+m.z,.000001f)
                assertEquals(a.bones.getValue(k).size,b.bones.getValue(k).size)
            }
            assertEquals(1f-.148f*w,a.bones.getValue(10).size.z,.00001f)
            assertEquals(.054f-.015f*w,a.wrist.y,.00001f)
            for(k in listOf(10,15))assertTrue(point(a,k).z>0 && point(a,k-1).z<0)
        }
    }
    @Test fun fingersCurlSeparatelyAndRestoreTheirOriginalShape() {
        val frame=at(1).copy(weight=1f)
        val open=frame.nodes(1f)
        val mid=frame.nodes(.28f)
        val shut=frame.nodes(0f)
        assertEquals(shut[10],mid[10])
        assertNotEquals(shut[25],mid[25])
        assertNotEquals(shut[5],mid[5])
        val real=PilotAnatomy.solve(false,open,true)!!
        val anim=CupHandle.Transition()
        for(i in 1..24)assertNotNull(frame.pose(i/24f))
        repeat(18){anim.apply(false,real,frame,.016f)}
        val pose=anim.apply(false,real,frame,.016f)
        assertTrue(pose.bones.getValue(10).size.z<.9f)
        repeat(15){anim.apply(false,real,null,.016f)}
        assertSame(real,anim.apply(false,real,null,.016f))
    }
    @Test fun fullLossCancelsTheLoadOnEitherSide() {
        for(side in 0..1){
            val d=DeskDynamics{}
            val h=Grip(d.mug.center,1f)
            fun tick(g:Grip?)=d.tick(.016f,if(side==0)g else null,if(side==1)g else null,true)
            repeat(18){tick(h)}
            repeat(25){tick(h.copy(pos=h.pos+V(y=.17f)))}
            assertTrue(d.mug.bearing>.6f)
            repeat(20){tick(null)}
            assertEquals(-1,d.mug.side)
            assertEquals(0f,d.mug.bearing,0f)
        }
    }
    @Test fun dumpSkinMatricesForOfflineInspection() {
        val dir=File("build/reports/handle-fit").apply{mkdirs()}
        for(side in 0..1) for(step in 0..8){
            val pose=at(side).copy(weight=step/8f).pose(0f)!!
            File(dir,"load${side}_${step}.tsv").printWriter().use { out ->
                for(k in PilotAnatomy.anchors) {
                    val bone=pose.bones.getValue(k)
                    val v=bone.size
                    val axes=listOf(V(v.x,0f,0f),V(0f,v.y,0f),V(0f,0f,v.z)).map {
                        CupHandle.rotate(pose.rotation,CupHandle.rotate(bone.q,it)*pose.scale)
                    }
                    assertTrue(axes.all{it.length() in .80f..1.1f})
                    out.println(k.toString()+"\t"+(listOf(point(pose,k))+axes).flatMap{listOf(it.x,it.y,it.z)}.joinToString("\t"))
                }
            }
        }
    }
}
