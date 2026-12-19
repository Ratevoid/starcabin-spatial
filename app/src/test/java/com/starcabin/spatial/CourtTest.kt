package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class CourtTest{
    private val c=DreamGarden()
    private var time=0L
    private val hand=V(-3.31f,1.27f,-.21f)
    private fun finger(p:V,close:Boolean=false):CourtHand{
        val gap=V(if(close).007f else .035f)
        return CourtHand(p-gap,p+gap,if(close).95f else .05f)
    }
    private fun step(r:CourtHand?=null,l:CourtHand?=null){
        c.hands(++time*14,l,r)
        c.advance(.014f)
    }
    private fun waitFor(seconds:Float){repeat((seconds*72).toInt()){step()}}
    private fun greet(){
        repeat(90){step(finger(hand))}
        assertTrue(c.resting)
        assertEquals(finger(hand).index+V(0f,.012f),c.guide)
        step(finger(hand,true))
        assertEquals(1,c.owner)
    }
    @Test fun nonContactPinchStaleSampleLossAndReacquisition(){
        step(finger(hand));step(finger(hand,true))
        assertNull(c.owner)
        greet()
        repeat(25){step(finger(hand+V(0f,.01f*it),true))}
        time+=10
        step(finger(hand,true));assertNull(c.owner)
        assertFalse(c.remembered)
        greet()
        step();assertNull(c.owner)
        step(finger(hand,true));assertNull(c.owner)
        assertFalse(c.remembered)
    }
    @Test fun leftHandCanTakeTheVisitorButEmptyPinchCanStillWalk(){
        val far=finger(hand-V(.4f),true)
        repeat(80){step(finger(hand),finger(hand-V(.4f)))}
        step(finger(hand),far);assertNull(c.owner);assertTrue(c.canWalk)
        repeat(41){step(finger(hand),finger(hand-V(.4f-it*.01f)))}
        step(finger(hand),finger(hand,true));assertEquals(0,c.owner)
        step(finger(hand,true),finger(hand,true));assertEquals(0,c.owner)
        step(finger(hand,true),finger(hand));assertNull(c.owner)
        assertFalse(c.remembered)
    }
    @Test fun jumpCannotActivateHandOrWalkingUntilOpenAgain(){
        repeat(80){step(finger(hand),finger(hand-V(.4f)))}
        step(finger(hand),finger(hand,true))
        step(finger(hand),finger(hand,true))
        assertFalse(c.canWalk);assertNull(c.owner)
        step(finger(hand),finger(hand))
        step(finger(hand),finger(hand,true))
        assertFalse(c.canWalk);assertEquals(0,c.owner)
    }
    @Test fun echoRetracesActualThreeDimensionalOpenStrokeAndReturnsToCabin(){
        greet()
        val delta=V(-.18f,.18f,-.15f)
        repeat(31){step(finger(hand+delta*(it/30f),true))}
        step(finger(hand+delta))
        assertTrue(c.remembered);assertFalse(c.looping)
        assertTrue((c.path(0f)-hand).length()<.01f)
        assertTrue((c.path(.5f)-hand-delta).length()<.02f)
        assertEquals(c.path(.25f),c.path(.75f))
        c.cancel()
        assertTrue((c.souvenir(0f)-c.souvenir(1.9f)).length()>.09f)
    }
    @Test fun aLoopCirculatesAndReachesEveryDancer(){
        greet()
        repeat(65){
            val a=it*PI.toFloat()/32
            step(finger(hand+V(.15f*(cos(a)-1),.15f*sin(a)),true))
        }
        step(finger(hand))
        assertTrue(c.looping)
        assertTrue((c.path(.25f)-c.path(.75f)).length()>.25f)
        waitFor(.22f)
        for(i in 1..16)assertEquals(.15f,(c.dancer(i)-hand+V(.15f)).length(),.04f)
        val before=c.dancer(1)
        waitFor(.6f)
        assertTrue((before-c.dancer(1)).length()>.09f)
        assertFalse(c.linked)
    }
    @Test fun waveScattersThenVisitorReturns(){
        repeat(90){step(finger(hand))}
        repeat(4){step(finger(hand+V(.038f*it)))}
        assertFalse(c.resting)
        waitFor(.56f)
        assertTrue((c.dancer(1)-c.guide).length()>1f)
        repeat(150){step(finger(hand))}
        assertTrue(c.resting)
    }
    @Test fun bothGardensGrowAndReleaseFruitOnLocalPinch(){
        for(i in 0..1){
            val p=DreamGarden.fruit(i)
            step(finger(p));step(finger(p,true));assertFalse(c.seeds[i])
            repeat(100){step(finger(p))}
            step(finger(p,true));assertTrue(c.seeds[i])
        }
    }
    @Test fun queenCopiesOneWingAndOnlyWakesWithinTheGarden(){
        val high=finger(V(.1f,1.61f,-32f))
        repeat(130){step(high)};assertFalse(c.bloom)
        c.visit(V(0f,0f,-32f))
        repeat(26){step(high)}
        assertTrue(c.wings[1]>.9f&&c.wings[0]<.1f&&!c.bloom)
        repeat(70){step(high)};assertTrue(c.bloom)
    }
    @Test fun warpDockWalkExploreReturnAndLeave(){
        StarCabinStore.resetForTest()
        StarCabinStore.setMode(CabinMode.SPACE_CRUISE)
        val f=WorldFlight()
        f.aim(SectorId.BLACKHOLE_RUIN,true,true)
        fun fly(v:SpacePoint,n:Int){
            f.jets=v
            repeat(n){f.advance(.05f,if(f.guided)1f else 0f,0f,0f)}
            StarCabinStore.publishFlight(f)
        }
        fly(SpacePoint(),1500)
        val a=requireNotNull(f.approach)
        assertTrue(a.ready&&a.site.ruin&&a.p.z>80)
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
        fly(SpacePoint(y=-1.0),55);assertFalse(a.parked)
        fly(SpacePoint(z=1.0),330);fly(SpacePoint(),30)
        assertTrue(a.fix().pad&&!a.parked)
        fly(SpacePoint(y=-1.0),150)
        assertTrue(a.parked&&a.fix().contactSpeed<.24)
        val stationary=f.pos
        assertEquals(ExplorationMode.ON_FOOT_COURT,StarCabinStore.toggleAirlockDisembark())
        val deck=WalkingDeck()
        deck.boarding(a,c);deck.cross(1f,true)
        val home=deck.location
        fun walk(x:Float,z:Float){
            val d=V(x,0f,z)-deck.location
            deck.walk(.025f,V(),1f)
            repeat(1300){
                val r=V(x,0f,z)-deck.location
                if(r.length()<.075f){deck.stopDrag();return}
                deck.walk(.025f,r*(-.2f/r.length()),1f)
                c.visit(deck.location)
            }
            fail("Blocked at "+deck.location+" to "+x+","+z+" delta="+d)
        }
        assertFalse(c.inside(-16f,0f));assertFalse(c.inside(0f,-23f))
        walk(-15f,0f)
        step(finger(DreamGarden.seal))
        waitFor(1.3f);assertFalse(c.inside(-16f,0f))
        waitFor(1.3f);assertFalse(c.archive)
        walk(-19.7f,0f);assertTrue(c.archive)
        StarCabinStore.recordCourt(c)
        assertTrue(DeskRelic.STARCHART_PLAQUE in StarCabinStore.state.value.homePlacedRelics)
        walk(-14.5f,0f);walk(0f,-15f)
        assertTrue(c.linked);assertFalse(c.inside(0f,-23f))
        waitFor(4f);walk(0f,-33.15f)
        assertFalse(c.bloom)
        repeat(95){step(finger(V(.34f,1.1f,-33.45f)),finger(V(-.34f,1.1f,-33.45f)))}
        assertTrue(c.bloom)
        val credits=StarCabinStore.state.value.crystalCount
        repeat(9){StarCabinStore.recordCourt(c)}
        assertEquals(credits+2,StarCabinStore.state.value.crystalCount)
        waitFor(6f);assertEquals(1f,c.sun,0f)
        walk(0f,-15f);walk(home.x,-8.6f);walk(home.x,home.z)
        assertTrue(deck.atHatch());assertEquals(stationary,f.pos)
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
        fly(SpacePoint(y=1.0),66);fly(SpacePoint(z=-1.0),340)
        assertNull(f.approach)
        assertTrue(StarCabinStore.state.value.canPlot())
    }
}