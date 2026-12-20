package com.starcabin.spatial.model

import kotlin.math.hypot

/** Positions are in metres in the companion's parent space, relative to its feet. */
internal class SilverLift {
    private var start = -1L
    private var previous = -1L
    private var bottom = 0f
    fun reset() { start = -1L; previous = -1L }
    fun sample(time: Long, midpoint: V?): Boolean {
        if (midpoint == null || hypot(midpoint.x, midpoint.z) > .145f ||
            midpoint.y !in -.17f.. .09f) {
            reset()
            return false
        }
        if (previous >= 0 && time - previous !in 0L..100L) reset()
        if (previous == time) return false
        previous = time
        if (start < 0 || time - start > 1600 || midpoint.y < bottom) {
            if (midpoint.y > -.025f) { reset(); return false }
            bottom = midpoint.y
            start = time
        }
        if (time - start < 120L || midpoint.y - bottom < .065f || midpoint.y < -.035f) return false
        reset()
        return true
    }
}
