package com.starcabin.spatial

import com.starcabin.spatial.audio.*
import com.starcabin.spatial.model.*
import org.junit.Test
import org.junit.Assert.*

class MixTest {
    private val home=CabinState(mode=CabinMode.MR_DESK, sceneReady=true)
    private val ship=home.copy(mode=CabinMode.SPACE_CRUISE)
    @Test fun deskAndStartupAreSilent() {
        assertEquals(Tracks(), Mix().tracks(home))
        assertEquals(Tracks(), Mix().tracks(ship.copy(sceneReady=false)))
    }
    @Test fun onlyCabinAndSuitBedsAreAutomatic() {
        assertEquals(Tracks(null,"audio/cabin.ogg"), Mix().tracks(ship))
        assertEquals(Tracks(null,"audio/suit.ogg"), Mix().tracks(ship.copy(explorationMode=ExplorationMode.WRECK)))
    }
    @Test fun radioDoesNotOverrideMute() {
        for(station in RadioStation.entries) {
            val st=ship.copy(lockedStation=station)
            assertEquals(Tracks(), Mix(music=true,muted=true).tracks(st))
            assertEquals(Tracks(station.bgmAsset,null), Mix(music=true,ambience=false).tracks(st))
            assertNull(Mix().tracks(st).music)
        }
    }
}
