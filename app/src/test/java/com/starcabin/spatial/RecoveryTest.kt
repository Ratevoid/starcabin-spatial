package com.starcabin.spatial

import com.starcabin.spatial.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RecoveryTest {
    private val store = StarCabinStore
    private val current get() = store.state.value
    @Before fun reset() = store.resetForTest()

    @Test fun frameHitchCrossesOnce() {
        val clock = PhaseClock()
        var swaps = 0
        assertTrue(clock.begin())
        assertFalse(clock.begin())
        clock.step(.95f) { swaps++ }
        assertEquals(0,swaps)
        clock.step(1.15f) { swaps++ }
        clock.step(.2f) { swaps++ }
        assertEquals(1,swaps)
        assertFalse(clock.running)
        assertTrue(clock.begin())
    }

    @Test fun noDuplicateRewardOrHaul() {
        store.setMode(CabinMode.MR_DESK)
        assertTrue(store.beginHaul())
        assertFalse(store.beginHaul())
        assertFalse(store.openOrPack())
        store.finishHaul()
        assertTrue(store.openOrPack())
        assertEquals(1,current.salvageTrips)
        val balance = current.crystalCount
        assertTrue(store.openOrPack())
        assertFalse(store.openOrPack())
        assertEquals(balance,current.crystalCount)
        assertTrue(DeskRelic.VOYAGER_PROBE in current.collectedRelics)
    }

    @Test fun shelfGateAndReturn() {
        store.selectSector(SectorId.SATURN_RINGS)
        assertEquals(ExplorationMode.WRECK,store.toggleAirlockDisembark())
        assertFalse(store.openOnShelf())
        store.setOnFootWaypoint(1,"07")
        assertFalse(store.beginHaul())
        store.transmitting(true)
        assertFalse(store.openOnShelf())
        store.transmitting(false)
        val balance=current.crystalCount
        assertTrue(store.openOnShelf())
        assertEquals(Cargo.OPEN,current.cargo)
        assertFalse(store.openOnShelf())
        assertTrue(DeskRelic.VOYAGER_PROBE in current.homePlacedRelics)
        assertEquals(ExplorationMode.IN_COCKPIT,store.toggleAirlockDisembark())
        store.setMode(CabinMode.MR_DESK)
        assertEquals(Cargo.FREE,current.cargo)
        assertFalse(store.openOrPack())
        assertEquals(balance+2,current.crystalCount)
    }

    @Test fun leavingWithoutOpeningGivesNothing() {
        store.selectSector(SectorId.SATURN_RINGS)
        store.toggleAirlockDisembark()
        store.setOnFootWaypoint(1,"07")
        store.toggleAirlockDisembark()
        assertFalse(store.openOnShelf())
        assertEquals(0,current.salvageTrips)
    }

    @Test fun restoreUnopenedCargoAndCollection() {
        store.restoreRecovery(7,true)
        assertEquals(Cargo.IN_HOLD,current.cargo)
        assertTrue(DeskRelic.STATION_HOLO in current.collectedRelics)
        assertTrue(DeskRelic.VOYAGER_PROBE in current.homePlacedRelics)
        assertEquals(7,current.salvageTrips)
    }

    @Test fun noModeChangeDuringTransmission() {
        store.transmitting(true)
        store.setThrottle(0f)
        assertFalse(store.toggleExteriorView())
        assertEquals(CabinMode.SPACE_CRUISE,current.mode)
        assertFalse(store.beginHaul())
        store.transmitting(false)
        assertFalse(store.busy)
    }
}
