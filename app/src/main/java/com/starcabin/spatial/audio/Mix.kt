package com.starcabin.spatial.audio

import com.starcabin.spatial.model.*

data class Mix(val music: Boolean = false, val ambience: Boolean = true,
               val effects: Boolean = true, val muted: Boolean = false) {
    fun tracks(st: CabinState): Tracks {
        if (muted) return Tracks()
        val room = when {
            !ambience || st.mode == CabinMode.MR_DESK || !st.sceneReady -> null
            st.explorationMode == ExplorationMode.IN_COCKPIT -> "audio/cabin.ogg"
            else -> "audio/suit.ogg"
        }
        return Tracks(if (music) (st.lockedStation ?: st.station).bgmAsset else null, room)
    }
}
data class Tracks(val music: String? = null, val ambience: String? = null)
