package com.starcabin.spatial.platform

import android.app.Application
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.Cargo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.pico.spatial.ui.foundation.dsl.launch
import com.starcabin.spatial.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        android.util.Log.i("StarCabinBoot","PROCESS_BOUND")
        // Finish Android process binding, then register stages before the first
        // activity transaction looks up its SpatialContainer.
        check(android.os.Handler(mainLooper).postAtFrontOfQueue { ensureSpatialSession() })
    }

    // Only the launch activity hosts a spatial session. Do not synchronously
    // load the compositor while Android is binding the application process.
    private var registered=false
    @androidx.annotation.MainThread
    fun ensureSpatialSession() {
        if(registered)return
        android.util.Log.i("StarCabinBoot","SESSION_BEGIN")
        val log = getSharedPreferences("salvage", MODE_PRIVATE)
        fun relics(key: String) = DeskRelic.entries.filter { it.name in log.getStringSet(key,emptySet()).orEmpty() }.toSet()
        StarCabinStore.restoreRecovery(log.getInt("trips",0),log.getBoolean("pending",false),
            log.getInt("crystals",3),log.getInt("score",0),relics("owned"),
            if (log.contains("placed")) relics("placed") else null)
        CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate).launch {
            StarCabinStore.state.distinctUntilChangedBy {
                listOf(it.cargo,it.salvageTrips,it.crystalCount,it.score,it.collectedRelics,it.homePlacedRelics)
            }.collect { st ->
                log.edit().putInt("trips",st.salvageTrips).putBoolean("pending",st.cargo == Cargo.IN_HOLD)
                    .putInt("crystals",st.crystalCount).putInt("score",st.score)
                    .putStringSet("owned",st.collectedRelics.map { it.name }.toSet())
                    .putStringSet("placed",st.homePlacedRelics.map { it.name }.toSet()).apply()
            }
        }
        launch(::mainApp)
        registered=true
        android.util.Log.i("StarCabinBoot","SESSION_READY")
    }
}
