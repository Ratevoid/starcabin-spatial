package com.starcabin.spatial.platform

import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.starcabin.spatial.audio.CabinSoundEngine

private const val TAG = "StarCabinLaunch"

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // SpatialStubActivity attaches the scene in super.onCreate.
        (application as SpatialApplication).ensureSpatialSession()
        super.onCreate(savedInstanceState)
        // Only request runtime permissions if not already granted (e.g. fresh install on real PICO Space Pro).
        window.decorView.postDelayed({ requestSpatialPermissionsIfNeeded() }, 1200L)
    }

    private fun requestSpatialPermissionsIfNeeded() {
        val perms = arrayOf(
            "com.picovr.permission.SPATIAL_DATA",
            "com.picovr.permission.HAND_TRACKING",
        )
        val missing = perms.filter {
            runCatching { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        }
        if (missing.isNotEmpty()) {
            Log.i(TAG, "Requesting runtime PICO spatial permissions: $missing")
            runCatching { requestPermissions(missing.toTypedArray(), 6034) }
                .onFailure { Log.w(TAG, "Permission request skipped on emulator/device", it) }
        }
    }

    override fun onResume() {
        super.onResume()
        CabinSoundEngine.resumeBgm()
    }

    override fun onPause() {
        CabinSoundEngine.pauseBgm()
        super.onPause()
    }
}
