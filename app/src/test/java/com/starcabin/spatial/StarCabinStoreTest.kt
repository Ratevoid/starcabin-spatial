package com.starcabin.spatial

import com.starcabin.spatial.kit.SpatialRoomAdaptiveShipKit
import com.starcabin.spatial.model.CabinMode
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.ExplorationMode
import com.starcabin.spatial.model.RadioStation
import com.starcabin.spatial.model.SectorId
import com.starcabin.spatial.model.ShipRoomLayout
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.model.SurfaceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.starcabin.spatial.model.WorldFlight
import com.starcabin.spatial.model.SpacePoint
import com.starcabin.spatial.model.FlightChart
import com.starcabin.spatial.model.Drive
import org.junit.Before
import org.junit.Test

class StarCabinStoreTest {

    @Before
    fun setUp() {
        StarCabinStore.resetForTest()
        FlightChart.close()
        FlightChart.poll()
    }

    @Test fun tableAndPilotStayWithTheActualVesselUntilSafeToDisembark() {
        StarCabinStore.requestDockTable(true)
        assertFalse(StarCabinStore.state.value.dockRequested)
        StarCabinStore.setMode(CabinMode.SPACE_CRUISE)
        val f=WorldFlight()
        repeat(640){ f.advance(.05f,if(f.approach==null&&!f.braking)1f else 0f,0f,0f) }
        fun push(v:SpacePoint,n:Int) {
            f.jets=v
            repeat(n){f.advance(.05f,0f,0f,0f)}
            StarCabinStore.publishFlight(f)
        }
        push(SpacePoint(z=1.0),300)
        push(SpacePoint(-1.0),38)
        push(SpacePoint(),20)
        val before=StarCabinStore.state.value.fix
        assertTrue(before.landing!!.position.x in -2.1..-1.9)
        StarCabinStore.requestDockTable(true)
        assertTrue(StarCabinStore.state.value.dockRequested)
        assertFalse(StarCabinStore.state.value.dockVolumeReady)
        StarCabinStore.dockVolumeLoaded()
        assertTrue(StarCabinStore.state.value.dockVolumeReady)
        assertEquals(before,StarCabinStore.state.value.fix)
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
        val down=SpacePoint(y=-1.0)
        push(down,8)
        assertTrue(f.approach!!.p.x>before.landing!!.position.x)
        assertEquals(before.landing!!.clearance,f.approach!!.clearance,1e-6)
        StarCabinStore.requestDockTable(false)
        assertFalse(StarCabinStore.state.value.dockVolumeReady)
        val a=f.approach!!
        var lockFrames=0
        repeat(180) {
            if(!a.parked) {
                push(down,1)
                if(!a.parked&&a.fix().latch>0) {
                    lockFrames++
                    assertEquals(0.0,a.clearance,.0001)
                    assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
                }
            }
        }
        assertTrue(lockFrames>=12)
        assertTrue(a.parked)
        assertTrue(a.fix().contactSpeed in .05..0.18)
        StarCabinStore.setThrottle(.8f)
        assertEquals(0f,StarCabinStore.state.value.throttle,0f)
        StarCabinStore.requestDockTable(true)
        StarCabinStore.dockVolumeLoaded()
        assertEquals(ExplorationMode.ON_FOOT_HANGAR,StarCabinStore.toggleAirlockDisembark())
        assertFalse(StarCabinStore.state.value.dockRequested)
        assertFalse(StarCabinStore.state.value.dockVolumeReady)
    }

    private fun approach(f:WorldFlight,to:SectorId){
        StarCabinStore.setMode(CabinMode.SPACE_CRUISE)
        fun fly(input:SpacePoint,count:Int){
            f.jets=input
            repeat(count){ f.advance(.1f,0f,0f,0f) }
            f.jets=SpacePoint()
            StarCabinStore.publishFlight(f)
        }
        if(f.approach?.parked==true){
            fly(SpacePoint(y=1.0),50)
            fly(SpacePoint(z=-1.0),190)
            assertNull(f.approach)
        }
        val before=StarCabinStore.state.value.fix
        StarCabinStore.selectSector(to)
        assertEquals(before,StarCabinStore.state.value.fix)
        val request=requireNotNull(FlightChart.poll())
        assertEquals(Drive.CRUISE,request.drive)
        assertEquals(to,request.target)
        f.aim(to,true,true)
        repeat(600) {
            f.advance(.1f,if(f.guided)1f else 0f,0f,0f)
            StarCabinStore.publishFlight(f)
            if(!f.guided && f.speed==0.0) {
                assertEquals(to,f.near)
                if(to.canDisembark){
                    assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
                    fly(SpacePoint(),95)
                    if(to==SectorId.SKYDOME_HANGAR||to==SectorId.BLACKHOLE_RUIN)fly(SpacePoint(z=1.0),140)
                    fly(SpacePoint(),15)
                    fly(SpacePoint(y=-1.0),420)
                    assertTrue(requireNotNull(f.approach).parked)
                }
                return
            }
        }
        error("Never reached ${to.titleZh}")
    }

    @Test
    fun throttleLaunchTransitionsBetweenMrDeskAndSpaceCruise() {
        StarCabinStore.setMode(CabinMode.MR_DESK)
        StarCabinStore.setThrottle(0.05f)
        assertEquals(CabinMode.MR_DESK, StarCabinStore.state.value.mode)
        assertEquals(0f, StarCabinStore.state.value.speedKms, 0.01f)

        StarCabinStore.setThrottle(0.65f)
        assertEquals(CabinMode.SPACE_CRUISE, StarCabinStore.state.value.mode)
        assertEquals(0f,StarCabinStore.state.value.speedKms,0f)
        val sim=WorldFlight()
        sim.advance(.1f,.65f,0f,0f)
        StarCabinStore.publishFlight(sim)
        assertTrue(StarCabinStore.state.value.speedKms>0f)
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
        StarCabinStore.setThrottle(0f)
        assertEquals(CabinMode.SPACE_CRUISE,StarCabinStore.state.value.mode)
    }

    @Test
    fun onFootAirlockDisembarkHangarTradeAndEuropaExtractionWorkEndToEnd() {
        // 1) Warp to Skydome VII Space Station & disembark on foot!
        val sim=WorldFlight()
        approach(sim,SectorId.SKYDOME_HANGAR)
        assertEquals(SectorId.SKYDOME_HANGAR, StarCabinStore.state.value.sector)
        assertEquals(ExplorationMode.IN_COCKPIT, StarCabinStore.state.value.explorationMode)

        val expHangar = StarCabinStore.toggleAirlockDisembark()
        assertEquals(ExplorationMode.ON_FOOT_HANGAR, expHangar)
        assertEquals(ExplorationMode.ON_FOOT_HANGAR, StarCabinStore.state.value.explorationMode)

        // Claim STATION_HOLO (TABLE) and STARCHART_PLAQUE (WALL) using starting 3 crystals
        assertTrue(StarCabinStore.tradeOrClaimTrophy(DeskRelic.STATION_HOLO))
        assertTrue(DeskRelic.STATION_HOLO in StarCabinStore.state.value.collectedRelics)
        assertTrue(DeskRelic.STATION_HOLO in StarCabinStore.state.value.homePlacedRelics)

        assertTrue(StarCabinStore.tradeOrClaimTrophy(DeskRelic.STARCHART_PLAQUE))
        assertEquals(SurfaceKind.WALL, DeskRelic.STARCHART_PLAQUE.surfaceKind)
        assertTrue(DeskRelic.STARCHART_PLAQUE in StarCabinStore.state.value.homePlacedRelics)

        // 2) Warp to Europa-IX Aurora Ice Planet, disembark on foot, pulse sonar, extract AURORA_CLUSTER & VOYAGER_PROBE!
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
        approach(sim,SectorId.EUROPA_CANYON)
        val expEuropa = StarCabinStore.toggleAirlockDisembark()
        assertEquals(ExplorationMode.ON_FOOT_EUROPA, expEuropa)
        StarCabinStore.triggerEuropaSonar()
        assertTrue(StarCabinStore.state.value.sonarActive)

        val firstFound = StarCabinStore.onEuropaRelicExtracted()
        assertEquals(DeskRelic.AURORA_CLUSTER, firstFound)
        val secondFound = StarCabinStore.onEuropaRelicExtracted()
        assertEquals(DeskRelic.VOYAGER_PROBE, secondFound)
        assertEquals(SurfaceKind.FLOOR, DeskRelic.VOYAGER_PROBE.surfaceKind)
        assertEquals(2, StarCabinStore.state.value.europaExtractedCount)

        // 3) Board back into ship, then return to real home MR Museum & toggle wall plaque placement!
        val backInShip = StarCabinStore.toggleAirlockDisembark()
        assertEquals(ExplorationMode.IN_COCKPIT, backInShip)
        StarCabinStore.setMode(CabinMode.MR_DESK)
        assertEquals(CabinMode.MR_DESK, StarCabinStore.state.value.mode)
        assertFalse(StarCabinStore.toggleHomePlacement(DeskRelic.STARCHART_PLAQUE))
        assertTrue(StarCabinStore.toggleHomePlacement(DeskRelic.STARCHART_PLAQUE))
    }

    @Test
    fun tractorCaptureUnlocksTrophiesAndAddsScore() {
        assertEquals(setOf(DeskRelic.STAR_CRYSTAL_JAR), StarCabinStore.state.value.collectedRelics)
        val first = StarCabinStore.onCrystalCaptured()
        assertEquals(DeskRelic.TIME_CAPSULE, first)
        val second = StarCabinStore.onCrystalCaptured()
        assertEquals(DeskRelic.MINI_PHONOGRAPH, second)
        assertTrue(StarCabinStore.state.value.score >= 600)
    }

    @Test
    fun continuousAnalogFmTuningDetectsStaticAndLocksTelemetryAndStation() {
        val staticLock = StarCabinStore.tuneFrequency(91.0f)
        assertNull(staticLock)
        assertNull(StarCabinStore.state.value.lockedStation)
        assertTrue(StarCabinStore.state.value.signalStrength < 0.3f)

        val arrayLock = StarCabinStore.tuneFrequency(94.2f)
        assertEquals(RadioStation.DEEP_SPACE_ARRAY, arrayLock)
        assertEquals(arrayLock, StarCabinStore.state.value.lockedStation)
        assertEquals(1f,StarCabinStore.state.value.signalStrength,.001f)

        val camperLock = StarCabinStore.tuneFrequency(101.6f)
        assertEquals(RadioStation.CAMPER_BEACON, camperLock)
        assertEquals(camperLock, StarCabinStore.state.value.lockedStation)
        assertEquals(1f,StarCabinStore.state.value.signalStrength,.001f)
    }

    @Test
    fun asteroidDodgingStreakAndGrazeShieldMechanicsWork() {
        StarCabinStore.onAsteroidDodged(nearMiss = true)
        StarCabinStore.onAsteroidDodged(nearMiss = true)
        assertEquals(2, StarCabinStore.state.value.dodgeStreak)
        assertEquals(2, StarCabinStore.state.value.bestDodgeStreak)
        assertTrue(StarCabinStore.state.value.score > 150)

        StarCabinStore.onAsteroidGrazed()
        assertEquals(0, StarCabinStore.state.value.dodgeStreak)
        assertEquals(85, StarCabinStore.state.value.shieldPct)
    }

    @Test
    fun deepSpaceTelemetryFocusTimerLanternAndExteriorViewWorkCleanly() {
        assertEquals(1, StarCabinStore.onDeepSpaceTelemetrySynced())
        assertTrue(DeskRelic.VOYAGER_PROBE in StarCabinStore.state.value.collectedRelics)
        assertTrue(StarCabinStore.state.value.score >= 200)

        assertTrue(StarCabinStore.state.value.lanternLit)
        assertFalse(StarCabinStore.toggleLantern())

        StarCabinStore.toggleFocusTimer()
        assertTrue(StarCabinStore.state.value.focusRunning)
        val before = StarCabinStore.state.value.focusSecondsLeft
        StarCabinStore.tickOneSecond()
        assertEquals(before - 1, StarCabinStore.state.value.focusSecondsLeft)
        assertNotNull(StarCabinStore.state.value.bannerText)

        assertTrue(StarCabinStore.toggleExteriorView())
        assertTrue(StarCabinStore.state.value.exteriorView)
        assertEquals(ExplorationMode.EXTERIOR_ORBIT, StarCabinStore.state.value.explorationMode)
        assertFalse(StarCabinStore.toggleExteriorView())
        assertEquals(ExplorationMode.IN_COCKPIT, StarCabinStore.state.value.explorationMode)
    }

    @Test
    fun roomAdaptiveLayoutAndPhysicalCourtAirlock() {
        assertEquals(ShipRoomLayout.COMPACT_DESK, SpatialRoomAdaptiveShipKit.classifyRoomLayout(1.6f, 1.5f, 1, 4))
        assertEquals(ShipRoomLayout.STANDARD_LIVING, SpatialRoomAdaptiveShipKit.classifyRoomLayout(2.6f, 2.2f, 1, 4))
        assertEquals(ShipRoomLayout.GRAND_HALL, SpatialRoomAdaptiveShipKit.classifyRoomLayout(3.8f, 3.0f, 1, 4))

        approach(WorldFlight(),SectorId.BLACKHOLE_RUIN)
        assertEquals(SectorId.BLACKHOLE_RUIN, StarCabinStore.state.value.sector)
        assertEquals(ExplorationMode.ON_FOOT_COURT,StarCabinStore.toggleAirlockDisembark())
        assertEquals(0,StarCabinStore.state.value.dysonAlignmentPct)
        assertFalse(StarCabinStore.state.value.dysonRingsAligned)
        assertFalse(DeskRelic.STARCHART_PLAQUE in StarCabinStore.state.value.collectedRelics)
        assertEquals(ExplorationMode.IN_COCKPIT,StarCabinStore.toggleAirlockDisembark())
    }
}
