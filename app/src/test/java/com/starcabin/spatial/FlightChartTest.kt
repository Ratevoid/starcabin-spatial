package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.After
import org.junit.Test

class FlightChartTest{
    private val origin=CabinState(mode=CabinMode.SPACE_CRUISE,sector=SectorId.SATURN_RINGS)
    @After fun done(){FlightChart.close();FlightChart.poll()}
    @Test fun allPortsRequireSecondAction(){
        for(a in SectorId.entries)for(b in SectorId.entries){
            val state=origin.copy(sector=a)
            FlightChart.show(state);FlightChart.preview(b)
            assertEquals(b,FlightChart.plan.value!!.target)
            val fix=FlightFix(at=SystemMap.ports[a.ordinal])
            if(a==b)assertEquals(0.0,fix.range(b),.001)
            else assertTrue(fix.range(b)>1000)
            assertEquals(b,FlightChart.take(state))
            assertNull(FlightChart.take(state))
        }
    }
    @Test fun abandonWithoutLeavingShip(){
        FlightChart.show(origin);FlightChart.preview(SectorId.EUROPA_CANYON)
        FlightChart.close()
        assertNull(FlightChart.take(origin))
        FlightChart.show(origin);FlightChart.preview(SectorId.EUROPA_CANYON)
        assertNull(FlightChart.take(origin.copy(sector=SectorId.SKYDOME_HANGAR)))
    }
    @Test fun noWarpFromSuitHomeOrTransit(){
        listOf(origin.copy(explorationMode=ExplorationMode.WRECK),origin.copy(mode=CabinMode.MR_DESK),
            origin.copy(warpActive=true),origin.copy(exteriorView=true),origin.copy(hauling=true)).forEach{state->
            FlightChart.show(state);assertNull(FlightChart.plan.value)
            FlightChart.show(origin);FlightChart.preview(SectorId.BLACKHOLE_RUIN)
            assertNull(FlightChart.take(state))
        }
    }
    @Test fun onlyPositiveCrossingCommits(){
        val sensor=ChartThrottle()
        val p=ChartPlan(origin.sector,SectorId.SKYDOME_HANGAR)
        assertFalse(sensor.crossing(p,1f));assertFalse(sensor.crossing(p,.75f))
        assertFalse(sensor.crossing(p,.36f));assertTrue(sensor.crossing(p,.75f))
        assertFalse(sensor.crossing(p,.79f));assertFalse(sensor.crossing(p,.4f))
        assertFalse(sensor.crossing(p.copy(target=SectorId.EUROPA_CANYON),1f))
    }
    @Test fun slideBeforeSwivel(){
        assertEquals(Swivel(0f,0f),swivel(13f))
        assertTrue(swivel(45f).travel>0f);assertEquals(0f,swivel(45f).angle,.001f)
        assertEquals(.212f,swivel(90f).travel,.001f)
        assertEquals(swivel(110f).angle,-swivel(-110f).angle,.01f)
        assertEquals(180f,kotlin.math.abs(swivel(180f).angle),.01f)
        assertEquals(swivel(0f),swivel(360f))
    }
}