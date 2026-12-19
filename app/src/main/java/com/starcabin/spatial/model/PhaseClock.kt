package com.starcabin.spatial.model

/** One world swap per crossing. A slow frame must not skip the midpoint. */
class PhaseClock {
    var running = false
        private set
    var progress = 0f
        private set
    private var swapped = false
    fun begin(): Boolean {
        if (running) return false
        swapped = false
        running = true
        progress = 0f
        return true
    }
    fun step(seconds: Float, midpoint: () -> Unit) {
        if (!running) return
        progress = (progress + seconds.coerceAtLeast(0f) / 2f).coerceAtMost(1f)
        if (!swapped && progress >= .5f) {
            swapped = true
            midpoint()
        }
        if (progress >= 1f) running = false
    }
}
