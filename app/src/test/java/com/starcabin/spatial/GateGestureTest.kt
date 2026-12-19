package com.starcabin.spatial.model

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class GateGestureTest {
    private val eye=V(0f,1.55f,0f)
    private fun room()=GateRoom(eye).apply{
        val a=V(-3f,0f,-3f); val b=V(3f,0f,-3f)
        val c=V(3f,0f,3f);val d=V(-3f,0f,3f)
        face(a,b,c,true);face(a,c,d,true)
    }
    private fun pinch(x:Float,value:Float=1f,z:Float=-.5f,y:Float=1.21f)=GatePinch(V(x,y,z),value)
    private val gate=GateGesture()
    private val target=DoorPose(V(0f,1f,-1.325f),1.512f,2.05f,0f)
    private fun deploy(room:GateRoom){assertTrue(gate.deploy(target,room))}
    private fun regrab(room:GateRoom){
        val old=gate.fixed!!
        gate.step(1,eye,null,pinch(old.width*.5f,1f,old.center.z,old.center.y),room)
        assertTrue(gate.active)
    }
    @Test fun releaseAndRegrabOneHand(){
        val room=room()
        deploy(room)
        val old=gate.fixed!!
        val x=old.width/2;val y=old.center.y;val z=old.center.z
        gate.step(6,eye,null,pinch(0f,1f,z,y),room)
        assertFalse(gate.active)
        gate.step(7,eye,null,pinch(x,1f,z,y),room)
        assertTrue(gate.active)
        gate.step(8,eye,null,pinch(x+.12f,1f,z,y+.11f),room)
        for(i in 9L..10L)gate.step(i,eye,null,pinch(x+.12f,0f,z,y),room)
        assertEquals(.318f,gate.fixed!!.center.x,.001f)
        assertTrue(gate.fixed!!.height>old.height)
        assertEquals(old.yaw,gate.fixed!!.yaw,.001f)
        gate.step(11,eye,null,null,null)
        assertNull(gate.fixed)
    }
    @Test fun distantRimResizesAndRotates(){
        val room=room()
        deploy(room)
        val old=gate.fixed!!
        fun side(sign:Float)=GatePinch(eye+(old.center+V(sign*old.width/2)-eye)*.38f,1f)
        gate.step(6,eye,side(-1f),side(1f),room)
        assertTrue(gate.active)
        gate.step(7,eye,pinch(-.36f,1f,-.43f),pinch(.36f,1f,-.62f),room)
        for(i in 8L..9L)gate.step(i,eye,pinch(-.3f,0f),pinch(.3f,0f),room)
        assertTrue(gate.fixed!!.width>old.width)
        assertTrue(gate.fixed!!.yaw>.2f)
    }
    @Test fun lossNeverCommitsAndInterruptedRegrabRestores(){
        val room=room()
        deploy(room);regrab(room)
        val old=gate.fixed
        gate.step(-2,eye,null,null,room)
        assertEquals(old,gate.fixed);assertFalse(gate.active)
    }
    @Test fun delayedReleaseAfterPauseIsNotAccepted(){
        val room=room()
        deploy(room);regrab(room)
        val old=gate.fixed
        gate.step(500,eye,null,pinch(.24f,0f),room)
        assertFalse(gate.active);assertEquals(old,gate.fixed)
    }
    @Test fun clippedLargeFloorAndThinWall(){
        val m=GateRoom(eye)
        m.face(V(-50f,0f,-50f),V(0f,0f,50f),V(50f,0f,-50f),true)
        val pose=DoorPose(V(0f,1f,-1f),1.6f,2.1f,0f)
        assertNotNull(m.solve(pose,false))
        repeat(1500){m.face(V(0f,0f,-50f),V(0f,2f,50f),V(0f,.5f,-49f),false)}
        assertNull(m.solve(pose))
    }
    @Test fun automaticOpeningFitsNarrowFloorAndRejectsUnscannedGround(){
        val m=GateRoom(eye)
        assertNull(m.opening(eye,0f))
        val a=V(-.68f,0f,-2f); val b=V(.68f,0f,-2f)
        val c=V(.68f,0f,0f);val d=V(-.68f,0f,0f)
        m.face(a,b,c,true);m.face(a,c,d,true)
        val door=m.opening(eye,0f)!!
        assertTrue(door.width<1.32f && door.height>1.9f)
        assertNotNull(m.solve(door,false))
        m.face(V(-2f,.4f,-3f),V(2f,.4f,-3f),V(0f,.4f,2f),false)
        assertNull(m.opening(eye,0f))
    }
    @Test fun scanGapPreservesPlacementButNeverRestoresIntoFurniture(){
        val m=room()
        deploy(m)
        val old=gate.fixed
        gate.step(-2,eye,null,null,null)
        assertNull(gate.fixed);assertTrue(gate.waitingForScan)
        val blocked=room()
        blocked.face(V(-3f,.4f,-3f),V(3f,.4f,-3f),V(0f,.4f,1f),false)
        gate.step(-2,eye,null,null,blocked)
        assertNull(gate.fixed)
        gate.step(-2,eye,null,null,room())
        assertEquals(old,gate.fixed)
        gate.step(-2,eye,null,null,null)
        gate.closeDoor()
        gate.step(-2,eye,null,null,m)
        assertNull(gate.fixed)
    }
    @Test fun visualContinuityDoesNotAuthorizeInput(){
        val m=room()
        deploy(m)
        val old=gate.fixed!!
        assertSame(old,gate.displayPose(1000,false))
        gate.step(2,eye,null,pinch(old.width*.5f,1f,old.center.z,old.center.y),null)
        assertNull(gate.fixed)
        assertFalse(gate.active)
        assertSame(old,gate.displayPose(1700,true))
        assertNull(gate.displayPose(2251,true))
        gate.step(3,eye,null,null,m)
        assertSame(old,gate.displayPose(2300,false))
        gate.step(4,eye,null,null,null)
        assertSame(old,gate.displayPose(2400,true))
        val blocked=room()
        blocked.face(V(-3f,.4f,-3f),V(3f,.4f,-3f),V(0f,.4f,1f),false)
        gate.step(5,eye,null,null,blocked)
        assertNull(gate.displayPose(2410,false))
        assertNull(gate.displayPose(2420,true))
        gate.closeDoor()
        assertNull(gate.displayPose(2430,true))
    }
    @Test fun noScanNoPlacement(){assertFalse(gate.deploy(target,null));assertNull(gate.fixed)}
    @Test fun evenFullTwoHandPullDoesNotPlace(){
        val room=room()
        gate.step(1,eye,pinch(-.09f),pinch(.09f),room)
        gate.step(2,eye,pinch(-.28f),pinch(.28f),room)
        for(i in 3L..5L)gate.step(i,eye,pinch(-.24f,0f),pinch(.24f,0f),room)
        assertNull(gate.fixed);assertFalse(gate.active)
    }
    @Test fun furnitureAndScanChange(){
        val room=room()
        val p=DoorPose(V(0f,1f,-1.325f),1.512f,2.05f,0f)
        assertNotNull(room.solve(p,false))
        // A thin vertical side, with its edge inside the right jamb.
        room.face(V(.70f,0f,-1.55f),V(.70f,1f,-1.12f),V(.70f,0f,-1.12f),false)
        assertNull(room.solve(p,false))
        deploy(room)
        val placed=gate.fixed!!
        assertTrue(placed.center.x<-.13f)
        assertEquals(p.width,placed.width,.001f)
        assertEquals(p.yaw,placed.yaw,.001f)
        assertNotNull(room.solve(placed,false))
        assertNull(room.solve(p.copy(center=V(5f,0f,-1f))))
        val newRoom=room()
        newRoom.face(V(-2f,.8f,-2f),V(2f,.8f,-2f),V(0f,.8f,1f),false)
        gate.step(6,eye,null,null,newRoom)
        assertNull(gate.fixed)
        assertNull(newRoom.solve(p))
    }
}
