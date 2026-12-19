package com.starcabin.spatial
import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ReverseSnowTest {
    private val c=ReverseSnow()
    private val eye=V(0f,1.45f,0f)
    private val palm=V(.16f,1.14f,-.46f)
    private var f=Frame(POLE)
    private var ship=V(-2.36f,.917f,-.31f)
    private var tick=0L
    private fun finger(p:V,pinch:Boolean=false):CourtHand{
        val a=V(if(pinch).006f else .036f)
        return CourtHand(p-a,p+a,if(pinch).91f else .05f)
    }
    private fun frame(r:CourtHand?=null,l:CourtHand?=null,s:ReverseSnow=c){
        s.tick(.014f,++tick*14L,f,f.n.ground(),eye,ship,l,r)
    }
    private fun catch(p:V){
        repeat(90){frame(finger(p))}
        assertTrue((p-c.flakes.first()).length()<.050f)
        frame(finger(p,true));assertTrue(c.held);assertFalse(c.allowWalk)
    }
    private fun settle(){
        repeat(480){frame()}
        assertFalse(c.held||c.flying)
    }
    private fun place(p:V){
        catch(p);frame(finger(p));assertTrue(c.flying);settle()
    }
    @Test fun idleSnowRisesAndMissCannotThrow(){
        frame()
        val y=c.flakes[1].y
        repeat(25){frame()}
        assertTrue(c.flakes[1].y>y+.04f)
        frame(finger(palm));frame(finger(palm+V(.7f),true))
        assertFalse(c.held)
        settle();assertTrue(c.flowers.isEmpty())
    }
    @Test fun pullControlsRealRootHeightAndNoDragOrLossFiresAThrow(){
        catch(palm)
        val left=palm-V(.09f)
        frame(finger(palm,true),finger(left))
        frame(finger(palm,true),finger(left,true))
        repeat(31){frame(finger(palm,true),finger(left+V(-it*.017f,it*.008f),true))}
        assertTrue(c.pulling&&c.stretch>.97f&&c.tilt>.7f&&!c.allowWalk)
        frame(finger(palm,true),finger(left))
        frame(finger(palm),finger(left))
        settle()
        val a=c.flowers.single()
        assertEquals(1.38f,a.height,.01f)
        assertEquals(palm.x,a.local.x,.02f)
        assertEquals(palm.z,a.local.z,.02f)
        assertEquals(0f,a.local.y,.01f)
        assertTrue(c.allowWalk)
        catch(a.heart)
        assertTrue(c.lifted(a))
        tick+=9
        frame(finger(a.heart,true))
        assertFalse(c.held||c.flying||c.lifted(a))
        assertEquals(1,c.flowers.size)
    }
    @Test fun throwDependsOnReleaseVelocityAndIgnoresShip(){
        catch(palm)
        repeat(9){frame(finger(palm-V(z=.019f*it),true))}
        frame(finger(palm-V(z=.17f)));settle()
        assertTrue(c.flowers.single().local.z< -1.9f)
        ship=V(palm.x,.917f,palm.z)
        catch(palm);frame(finger(palm));assertFalse(c.flying);settle()
        assertEquals(1,c.flowers.size)
    }
    @Test fun touchingOnePropagatesOnceByDistance(){
        place(palm-V(.6f));place(palm+V(.62f))
        val a=c.flowers.first()
        val b=c.flowers.last()
        frame(finger(a.heart))
        assertTrue(a.pulse>.95f&&b.pulse==0f)
        repeat(26){frame(finger(a.heart))}
        assertTrue(b.pulse>.9f&&a.pulse<b.pulse)
        repeat(125){frame(finger(a.heart))}
        assertEquals(0f,b.pulse,0f)
    }
    @Test fun transplantCommitsOnlyWhenItLands(){
        place(palm)
        val a=c.flowers.single()
        catch(a.heart)
        repeat(32){frame(finger(a.heart+V(-it*.02f),true))}
        val p=a.heart-V(.62f)
        repeat(22){frame(finger(p,true))}
        assertEquals(c.save(),ReverseSnow(c.save()).save())
        frame(finger(p));settle()
        assertEquals(1,c.flowers.size)
        assertEquals(p.x,c.flowers.single().local.x,.025f)
        assertEquals(2,c.revision)
    }
    @Test fun antipodeSeedsArePlanetFixedSurviveRelaunchAndReturnToShip(){
        val flight=WorldFlight()
        flight.aim(SectorId.EUROPA_CANYON,true,true)
        repeat(860){flight.advance(.05f,if(flight.guided)1f else 0f,0f,0f)}
        val a=requireNotNull(flight.approach)
        a.orbit()
        repeat(640){flight.advance(.05f,0f,0f,0f)}
        flight.jets=SpacePoint(y=-1.0)
        repeat(800){flight.advance(.05f,0f,0f,0f)}
        assertTrue(a.parked)
        val walker=Trek(a)
        f=walker.frame
        assertTrue(f.n.y< -.99999)
        place(palm)
        val bloom=c.flowers.single()
        assertEquals(bloom.root.unit().ground(),bloom.root.length()-RADIUS,.0001)
        val root=bloom.root
        c.leave()
        c.viewFrom(a.frame,a.altitude)
        assertEquals(2.36f+palm.x,bloom.local.x,.02f)
        assertEquals(.31f+palm.z,bloom.local.z,.02f)
        val restored=ReverseSnow("broken\nNaN,5,7,0,0,0\n"+c.save())
        repeat(50){walker.step(0.0,-.1,true)}
        f=walker.frame;frame(s=restored)
        assertTrue(restored.flowers.single().local.z>3.9f)
        assertTrue((root-restored.flowers.single().root).length()<.001)
        repeat(50){walker.step(0.0,.1,true)}
        f=walker.frame;frame(s=restored)
        assertTrue(walker.distance<.1)
        assertEquals(palm.z,restored.flowers.single().local.z,.10f)
        flight.jets=SpacePoint(y=1.0)
        repeat(950){flight.advance(.05f,0f,0f,0f)}
        assertNull(flight.approach)
    }
    @Test fun nineteenLandingSitesKeepNewestEighteenInOrder(){
        val spots=mutableListOf<SpacePoint>()
        repeat(19){i->
            c.leave()
            f=Frame(POLE).move(0.0,2.0*i)
            place(palm)
            assertEquals(minOf(i+1,18),c.flowers.size)
            spots.add(c.flowers.last().root)
        }
        assertEquals(19,c.revision)
        val db=ReverseSnow(c.save())
        assertEquals(spots.drop(1),db.flowers.map{it.root})
        db.viewFrom(Frame(POLE),0.0)
        assertEquals(2f+palm.z,db.flowers.first().local.z,.01f)
    }

    @Test fun throwAcrossInputRatesAndFrozenFrames(){
        fun simulate(hz:Int):Float{
            val snow=ReverseSnow()
            var t=0
            fun send(h:CourtHand?){
                snow.tick(1f/hz,1000L*t++/hz,f,0.0,eye,ship,null,h)
            }
            repeat(hz){send(finger(palm))}
            send(finger(palm,true))
            assertTrue(snow.held)
            repeat(hz/4){i->send(finger(palm-V(z=(i+1)*1.5f/hz),true))}
            send(finger(palm-V(z=.375f)))
            assertTrue(snow.flying)
            repeat(hz*3){send(null)}
            assertEquals(1,snow.revision)
            return snow.flowers.single().local.z
        }
        val outcomes=listOf(30,60,72,90,120).map(::simulate)
        println("30,60,72,90,120 Hz landing Z = $outcomes m")
        assertTrue(outcomes.max()-outcomes.min()<.1f)
        assertTrue(outcomes.all{it< -2.6f})
        c.tick(0f,0,f,0.0,eye,ship,null,null)
        assertTrue(c.flakes.all{it.length().isFinite()})
    }
}
