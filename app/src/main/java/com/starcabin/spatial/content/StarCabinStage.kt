package com.starcabin.spatial.content

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LocalStageImmersionManager
import com.pico.spatial.ui.platform.StageImmersionListener
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.ability.StageParamsUpdater
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.starcabin.spatial.COSMIC_STAGE_ID
import com.starcabin.spatial.RADIOLOG_TAG
import com.starcabin.spatial.RADIOLOG_WINDOW_ID
import com.starcabin.spatial.STARMAP_TAG
import com.starcabin.spatial.STARMAP_WINDOW_ID
import com.starcabin.spatial.StarCabinActionBridge
import com.starcabin.spatial.TROPHY_TAG
import com.starcabin.spatial.TROPHY_WINDOW_ID
import com.starcabin.spatial.audio.CabinSfx
import com.starcabin.spatial.audio.CabinSoundEngine
import com.starcabin.spatial.kit.DeskSurfaceAnchor
import com.starcabin.spatial.kit.RoomMeshScanner
import com.starcabin.spatial.kit.SpatialHomeMuseumKit
import com.starcabin.spatial.kit.SpatialRoomAdaptiveShipKit
import com.starcabin.spatial.model.ExplorationMode
import com.starcabin.spatial.model.CabinMode
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.RadioStation
import com.starcabin.spatial.model.SectorId
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.ui.RadioLogWindowContent
import com.starcabin.spatial.ui.RecenterPillContent
import com.starcabin.spatial.ui.StarMapWindowContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "StarCabinStage"

@Composable
fun StarCabinStage(startedInCosmicStage: Boolean = false) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    val haptics = LocalHandControllerHaptic.current
    val immersionManager = LocalStageImmersionManager.current
    val limbManager = LocalStageUpperLimbRenderModelManager.current
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()

    fun pulseHaptic(level: Int, freq: Int, durationMs: Int) {
        runCatching {
            val ht = HandControllerHapticType(level = level, frequency = freq, duration = durationMs)
            haptics.feedback(ht, HandController.Right)
            haptics.feedback(ht, HandController.Left)
        }
    }

    val scene = remember(startedInCosmicStage) {
        StarCabinScene(context, scope, ::pulseHaptic)
    }
    val qaMode = remember { readQaProp("debug.starcabin.mode").ifEmpty { readQaFile(context, "qa_mode.txt") } }
    val isQaRun = qaMode.isNotBlank()
    val hmdProvider = remember { runCatching { HMDTrackingProvider() }.getOrNull() }

    fun handleStationLockedAudio(st: RadioStation) {
        scene.onRadioStationLocked(st)
    }

    fun requestWarpSector(sec: SectorId) {
        if (StarCabinStore.busy || StarCabinStore.state.value.explorationMode == ExplorationMode.WRECK) return
        CabinSoundEngine.play(CabinSfx.WARP_JUMP)
        scene.warpToSector(sec)
        pulseHaptic(220, 125, 130)
    }

    fun requestAirlockToggle() {
        scene.beginTransfer()
    }

    fun requestDysonResonance() {
        scene.triggerDysonResonancePulse()
    }

    fun requestCycleRoomLayout() {
        CabinSoundEngine.play(CabinSfx.ROOM_MORPH, pitch = 1.15f)
        val profile = scene.roomAdaptiveKit?.cycleLayoutForPreview()
        if (profile != null) {
            StarCabinStore.updateRoomAdaptiveProfile(profile.layout, profile.autoDetected, profile.summaryZh)
            scene.applyRoomAdaptiveShipLayout(profile.layout)
        }
        pulseHaptic(155, 190, 65)
    }

    fun requestTradeOrPlaceTrophy(relic: DeskRelic) {
        val st = StarCabinStore.state.value
        val alreadyOwned = relic in st.collectedRelics
        if (alreadyOwned && st.mode == CabinMode.MR_DESK) {
            val nowPlaced = StarCabinStore.toggleHomePlacement(relic)
            CabinSoundEngine.play(if (nowPlaced) CabinSfx.SIGNAL_CHIME else CabinSfx.PROP_TACTILE)
            if (nowPlaced) scene.anchorTrophyInRealHome(relic)
            pulseHaptic(145, 195, 55)
        } else {
            val ok = StarCabinStore.tradeOrClaimTrophy(relic)
            CabinSoundEngine.play(if (ok) CabinSfx.SIGNAL_CHIME else CabinSfx.RADIO_CLICK)
            if (ok) {
                scene.anchorTrophyInRealHome(relic)
                pulseHaptic(185, 210, 80)
            } else {
                pulseHaptic(90, 110, 35)
            }
        }
    }

    fun requestLaunchOrLand() {
        if (StarCabinStore.busy) return
        if (StarCabinStore.state.value.explorationMode == ExplorationMode.WRECK) {
            scene.beginTransfer()
            return
        }
        val next = StarCabinStore.toggleLaunch()
        if (next == CabinMode.MR_DESK) CabinSoundEngine.play(CabinSfx.ROOM_MORPH)
        pulseHaptic(210, 140, 110)

        scope.launch {
            if (next == CabinMode.SPACE_CRUISE) {
                CabinSoundEngine.play(CabinSfx.WARP_JUMP)
                scene.beginLaunchSequence()
                // Keep the same MR stage and its room anchors through ordinary round trips.
                // The system Progressive container remains available for explicit OS immersion tests.
                if (!startedInCosmicStage && readQaProp("debug.starcabin.progressive") == "1") {
                    val result = runCatching {
                        navigator.openStage(
                            COSMIC_STAGE_ID,
                            StageStyle.Progressive,
                            null,
                            UpperLimbRenderMode.Visible,
                        )
                    }.onFailure {
                        Log.i(TAG, "openStage Progressive fallback to in-stage cruise: ${it.message}")
                    }.getOrNull()
                    val allowed = result is OpenStageResult.Allowed
                    StarCabinStore.setOsProgressiveStageActive(allowed)
                    Log.i(TAG, "PICO OS 6 openStage(COSMIC_STAGE_ID, Progressive) result=$result")
                }
            } else {
                scene.syncHomeMuseumAnchors()
                if (startedInCosmicStage) {
                    runCatching { navigator.closeStage() }
                        .onSuccess {
                            StarCabinStore.setOsProgressiveStageActive(false)
                            Log.i(TAG, "PICO OS 6 closeStage() returned to Mixed MR Home Museum")
                        }
                        .onFailure { Log.i(TAG, "closeStage fallback: ${it.message}") }
                }
            }
        }
    }

    // Own only the containers opened for this manoeuvre. Existing user windows
    // remain in place. Keep the attached pilot controls until the OS shows its own.
    LaunchedEffect(scene) {
        StarCabinStore.state.map { it.dockRequested }.distinctUntilChanged().collectLatest { open ->
            if(!open)return@collectLatest
            val ownMap=!StarCabinStore.state.value.detachedWindowsOpen
            try {
                if(ownMap) {
                    navigator.openWindowContainer(STARMAP_WINDOW_ID,STARMAP_TAG,null)
                    delay(450)
                }
                navigator.openWindowContainer("DockVolume","berth-07",null)
                delay(8500)
                if(!StarCabinStore.state.value.dockVolumeReady)StarCabinStore.requestDockTable(false)
                awaitCancellation()
            } catch(cancel:CancellationException) {
                throw cancel
            } catch(e:Exception) {
                Log.w(TAG,"Dock windows unavailable",e)
                StarCabinStore.requestDockTable(false)
            } finally {
                runCatching { navigator.closeWindowContainer("DockVolume","berth-07") }
                if(ownMap && !StarCabinStore.state.value.detachedWindowsOpen)
                    runCatching { navigator.closeWindowContainer(STARMAP_WINDOW_ID,STARMAP_TAG) }
            }
        }
    }

    fun toggleDetachedOsWindows() {
        val openNow = !StarCabinStore.state.value.detachedWindowsOpen
        if (openNow) {
            StarCabinStore.setDetachedWindowsOpen(true)
            scope.launch {
            runCatching {
                navigator.openWindowContainer(STARMAP_WINDOW_ID, STARMAP_TAG, null)
                delay(1200)
                if (!StarCabinStore.state.value.detachedWindowsOpen) return@launch
                navigator.openWindowContainer(TROPHY_WINDOW_ID, TROPHY_TAG, null)
                delay(800)
                if (!StarCabinStore.state.value.detachedWindowsOpen) return@launch
                navigator.openWindowContainer(RADIOLOG_WINDOW_ID, RADIOLOG_TAG, null)
                StarCabinStore.setDetachedWindowsOpen(true)
                Log.i(TAG, "PICO OS 6 opened ALL 3 detached WindowContainers")
            }.onFailure { StarCabinStore.setDetachedWindowsOpen(false); Log.w(TAG, "openWindowContainer failed: ${it.message}") }
            }
        } else {
            runCatching {
                navigator.closeWindowContainer(STARMAP_WINDOW_ID, STARMAP_TAG)
                navigator.closeWindowContainer(TROPHY_WINDOW_ID, TROPHY_TAG)
                navigator.closeWindowContainer(RADIOLOG_WINDOW_ID, RADIOLOG_TAG)
                StarCabinStore.setDetachedWindowsOpen(false)
                Log.i(TAG, "PICO OS 6 closed ALL 3 detached WindowContainers")
            }.onFailure { Log.w(TAG, "closeWindowContainer failed: ${it.message}") }
        }
        CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
        pulseHaptic(130, 175, 45)
    }

    fun rescanDeskAndRoom() {
        CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
        val anchor = scene.deskAnchor ?: DeskSurfaceAnchor(scene.stageRoot, scope, getEye=scene::stageEye) { surface ->
            scene.placeDesk(surface)
        }.also { scene.deskAnchor = it; it.start() }
        anchor.recalibrate()
        scene.roomMeshScanner?.apply { stop();start() }
        scene.homeMuseumKit?.start()
        scene.roomAdaptiveKit?.setManualOverride(null)
        scene.syncHomeMuseumAnchors()
        pulseHaptic(140, 160, 60)
    }

    LaunchedEffect(startedInCosmicStage) {
        CabinSoundEngine.init(context)
        if (startedInCosmicStage) {
            StarCabinStore.setOsProgressiveStageActive(true)
            StarCabinStore.setMode(CabinMode.SPACE_CRUISE)
            scene.beginLaunchSequence()
        } else if (!isQaRun) {
            val startMr = readQaProp("debug.starcabin.start_mr") != "0"
            if (startMr) {
                scene.armOpening()
                StarCabinStore.setMode(CabinMode.MR_DESK)
            }
        }
    }

    DisposableEffect(startedInCosmicStage) {
        scene.setFlightHandLayer = { virtual ->
            runCatching {
                limbManager.setUpperLimbRenderMode(
                    if (virtual) UpperLimbRenderMode.Hidden else UpperLimbRenderMode.Visible
                ) is StageParamsUpdater.UpdateResult.Success
            }.getOrDefault(false)
        }
        scene.autoFollowHmdEnabled = !isQaRun
        scene.onLaunchRequested = ::requestLaunchOrLand
        scene.onWarpSectorRequested = ::requestWarpSector

        StarCabinActionBridge.onRequestLaunchToggle = ::requestLaunchOrLand
        StarCabinActionBridge.onRequestWarpSector = ::requestWarpSector
        StarCabinActionBridge.onInspectVolume = {
            runCatching { navigator.openWindowContainer("RecoveryVolume","ring-view",null) }
                .onFailure { Log.w(TAG, "Exhibit window unavailable", it) }
        }
        StarCabinActionBridge.onSalvage = scene::salvage
        StarCabinActionBridge.onRequestAirlockToggle = ::requestAirlockToggle
        StarCabinActionBridge.onRequestTeleportNext = { scene.teleportToNextWaypoint() }
        StarCabinActionBridge.onRequestEuropaSonar = { scene.triggerEuropaSonar() }
        StarCabinActionBridge.onRequestEuropaExtract = { scene.triggerEuropaExtract() }
        StarCabinActionBridge.onRequestDysonResonance = ::requestDysonResonance
        StarCabinActionBridge.onRequestCycleRoomLayout = ::requestCycleRoomLayout
        StarCabinActionBridge.onRequestTradeOrPlaceTrophy = ::requestTradeOrPlaceTrophy
        StarCabinActionBridge.onRequestToggleExterior = {
            CabinSoundEngine.play(CabinSfx.ROOM_MORPH)
            StarCabinStore.toggleExteriorView()
            pulseHaptic(150, 165, 65)
        }
        StarCabinActionBridge.onRequestRecenter = {
            scene.recenterToHmd("bridge_btn")
            pulseHaptic(120, 180, 45)
        }
        StarCabinActionBridge.onRequestRescanDesk = ::rescanDeskAndRoom
        StarCabinActionBridge.onRequestTractorBeam = { scene.triggerTractorBeam() }
        StarCabinActionBridge.onRequestToggleDetachedWindows = ::toggleDetachedOsWindows
        StarCabinActionBridge.onStationLockedAudio = ::handleStationLockedAudio

        val hmdListener = object : DataProvider.DataListener<HMDTrackingData> {
            override fun onProvideData(data: HMDTrackingData) {
                scene.updateHmdPose(data.hmdPose.position, data.hmdPose.rotation)
            }
        }
        val handListener = object : DataProvider.DataListener<HandTrackingData> {
            override fun onProvideData(data: HandTrackingData) {
                runCatching {
                    val leftPinch = data.leftPinch
                    val rightPinch = data.rightPinch
                    val rightAimPos = data.rightAim?.aimPose?.position
                    scene.updateBareHandsWorkerSafe(
                        data = data,
                        leftPinchPos = leftPinch?.takeIf { it.isReady }?.pinchPose?.position,
                        leftPinchVal = if (leftPinch?.isReady == true) leftPinch.pinchValue else 0f,
                        rightPinchPos = rightPinch?.takeIf { it.isReady }?.pinchPose?.position,
                        rightPinchVal = if (rightPinch?.isReady == true) rightPinch.pinchValue else 0f,
                        rightAimPos = rightAimPos,
                    )
                }
            }
        }
        val immersionListener = object : StageImmersionListener {
            override fun onImmersionChanged(level: Int) {
                StarCabinStore.setOsImmersionLevel(level)
                if (!isQaRun && startedInCosmicStage && !StarCabinStore.busy) {
                    if (level >= 45 && StarCabinStore.state.value.mode == CabinMode.MR_DESK) {
                        StarCabinStore.setMode(CabinMode.SPACE_CRUISE)
                    } else if (level <= 15 && StarCabinStore.state.value.mode == CabinMode.SPACE_CRUISE) {
                        StarCabinStore.setMode(CabinMode.MR_DESK)
                    }
                }
            }
        }

        runCatching {
            hmdProvider?.addListener(hmdListener)
            hmdProvider?.start()
            hmdProvider?.latestData?.hmdPose?.let { p -> scene.updateHmdPose(p.position, p.rotation) }
        }.onFailure { Log.w(TAG, "HMDTrackingProvider skipped", it) }

        // LaunchActivity requests both grants after the stage may already be composed.
        // Rebind on a new grant without recreating the scene or doubling listeners.
        var handProvider:HandTrackingProvider?=null
        fun unbindHands(){
            handProvider?.let { provider ->
                runCatching { provider.removeListener(handListener) }
                runCatching { provider.stop() }
            }
            handProvider=null
        }
        fun granted(name:String)=context.checkSelfPermission("com.picovr.permission."+name)==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val permissions=scope.launch {
            var hadHands:Boolean?=null
            var hadMesh:Boolean?=null
            while(isActive){
                val handsGranted=granted("HAND_TRACKING")
                val meshGranted=granted("SPATIAL_DATA")
                if(hadHands!=handsGranted){
                    unbindHands()
                    if(hadHands==null || handsGranted)runCatching {
                        val provider=HandTrackingProvider()
                        handProvider=provider
                        provider.addListener(handListener)
                        provider.start()
                        Log.i(TAG,"GATE_INPUT hand provider started")
                    }.onFailure { unbindHands();Log.w(TAG,"Hand provider unavailable",it) }
                    hadHands=handsGranted
                }
                if(hadMesh!=null && hadMesh!=meshGranted){
                    scene.roomMeshScanner?.apply {
                        stop()
                        if(meshGranted)start()
                    }
                }
                hadMesh=meshGranted
                delay(1200)
            }
        }

        runCatching {
            immersionManager.addImmersionListener(immersionListener)
        }.onFailure { Log.d(TAG, "StageImmersionListener optional skip", it) }

        onDispose {
            scene.releaseFlightHands()
            scene.setFlightHandLayer = null
            runCatching { hmdProvider?.removeListener(hmdListener); hmdProvider?.stop() }
            permissions.cancel();unbindHands()
            runCatching { immersionManager.removeImmersionListener(immersionListener) }
            scene.dispose()
        }
    }

    // ULTRA-SHARP 760x860dp Retina Spatial Panels (placed 0.48–0.56m from eyes so EVERY character is razor-clear!)
    val leftWindowPanel = attachmentPanelComponent(size = panelSize(640.dp, 756.dp)) {
        StarMapWindowContent(
            isDetachedOsWindow = false,
            onToggleLaunch = ::requestLaunchOrLand,
            onSelectSector = ::requestWarpSector,
            onToggleAirlock = ::requestAirlockToggle,
            onTeleportNext = { scene.teleportToNextWaypoint() },
            onTriggerSonar = { scene.triggerEuropaSonar() },
            onTriggerExtract = { scene.triggerEuropaExtract() },
            onDysonResonance = ::requestDysonResonance,
            onCycleRoomLayout = ::requestCycleRoomLayout,
            onRecenter = {
                scene.recenterToHmd("panel_btn")
                pulseHaptic(120, 180, 45)
            },
            onRescanDesk = ::rescanDeskAndRoom,
            onSteerNudge = { dx, dy ->
                CabinSoundEngine.play(CabinSfx.PROP_TACTILE, pitch = 1.1f)
                StarCabinStore.nudgeSteer(dx, dy)
                pulseHaptic(125, 170, 35)
            },
            onToggleDetachedWindows = ::toggleDetachedOsWindows,
            onToggleExteriorView = {
                CabinSoundEngine.play(CabinSfx.ROOM_MORPH)
                StarCabinStore.toggleExteriorView()
                pulseHaptic(150, 165, 65)
            },
        )
    }

    val rightWindowPanel = attachmentPanelComponent(size = panelSize(640.dp, 756.dp)) {
        RadioLogWindowContent(
            isDetachedOsWindow = false,
            onNudgeFreq = { delta ->
                CabinSoundEngine.play(CabinSfx.RADIO_CLICK, pitch = if (delta > 0f) 1.08f else 0.94f)
                StarCabinStore.nudgeFrequency(delta)?.let(::handleStationLockedAudio)
                pulseHaptic(95, 210, 28)
            },
            onCycleStation = { delta ->
                CabinSoundEngine.play(CabinSfx.RADIO_CLICK)
                val st = StarCabinStore.cycleStation(delta)
                handleStationLockedAudio(st)
                pulseHaptic(115, 200, 38)
            },
            onTriggerTractor = { scene.triggerTractorBeam() },
            onTradeOrPlaceTrophy = ::requestTradeOrPlaceTrophy,
            onToggleFocus = {
                CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                StarCabinStore.toggleFocusTimer()
            },
            onToggleLantern = {
                CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                StarCabinStore.toggleLantern()
            },
        )
    }

    val collectionGlass=attachmentPanelComponent(size=panelSize(640.dp,400.dp)){com.starcabin.spatial.ui.DeckGlass(0,scene::deckCommand)}
    val routeGlass=attachmentPanelComponent(size=panelSize(640.dp,400.dp)){com.starcabin.spatial.ui.DeckGlass(1,scene::deckCommand)}
    val statusGlass=attachmentPanelComponent(size=panelSize(640.dp,400.dp)){com.starcabin.spatial.ui.DeckGlass(2,scene::deckCommand)}
    val wristGlass=attachmentPanelComponent(size=panelSize(470.dp,118.dp)){com.starcabin.spatial.ui.DeckGlass(3,scene::deckCommand)}
    val flightGlass=attachmentPanelComponent(size=panelSize(1160.dp,116.dp)){com.starcabin.spatial.ui.DeckGlass(4,scene::deckCommand)}
    val expeditionPanel=attachmentPanelComponent(size=panelSize(1024.dp,356.dp)){
        com.starcabin.spatial.ui.ExpeditionGlass(scene.expeditionUi,scene::expeditionAction)
    }
    val recenterPanel = attachmentPanelComponent(size = panelSize(520.dp, 96.dp)) {
        RecenterPillContent(onRecenter = {
            if(StarCabinStore.state.value.explorationMode==com.starcabin.spatial.model.ExplorationMode.ON_FOOT_COURT)scene.beginTransfer()
            else if(!scene.rescueTap())scene.recenterToHmd("follow_pill")
            pulseHaptic(140, 180, 50)
        },onCourt=scene::startCourt,onFrost=scene::startFrost)
    }

    LaunchedEffect(scene) {
        var lastNs = System.nanoTime()
        var lastNsPhase = lastNs
        var oneSecAcc = 0f
        while (isActive) {
            val now = System.nanoTime()
            val elapsed = (now - lastNs) / 1_000_000_000f
            val dt = elapsed.coerceIn(0.008f, 0.05f)
            lastNs = now
            scene.tickPhase(((now-lastNsPhase)/1_000_000_000f).coerceIn(0f,.25f))
            lastNsPhase = now
            scene.tick(dt,elapsed)
            oneSecAcc += dt
            if (oneSecAcc >= 1.0f) {
                oneSecAcc -= 1.0f
                StarCabinStore.tickOneSecond()
            }
            delay(20)
        }
    }

    // Real PICO Desk + Whole-Room Home Museum Kit + Room-Adaptive Ship Floorplan Kit + Room Mesh Scanner
    LaunchedEffect(scene, isQaRun) {
        val meshScanner = RoomMeshScanner(scene.roomLightRoot, scope) { count ->
            StarCabinStore.setRoomMeshCount(count)
        }.also {
            scene.roomMeshScanner = it
            it.attach()
            it.start()
        }

        val museumKit = SpatialHomeMuseumKit(context, scene.stageRoot, scope) { t, f, w ->
            val summary = if (t + f + w > 0) {
                "真屋平面已锁 · 桌$t / 地$f / 墙$w"
            } else {
                "客厅空间已就绪 · 桌面/地板/墙面可锚定"
            }
            StarCabinStore.setRealHomeSurfaceSummary(summary)
        }.also {
            scene.homeMuseumKit = it
            it.start()
        }

        val adaptiveKit = SpatialRoomAdaptiveShipKit(scene.stageRoot, scope) { profile ->
            StarCabinStore.updateRoomAdaptiveProfile(profile.layout, profile.autoDetected, profile.summaryZh)
            scene.applyRoomAdaptiveShipLayout(profile.layout)
        }.also {
            scene.roomAdaptiveKit = it
            it.start()
        }

        if (!isQaRun) {
            val anchor = DeskSurfaceAnchor(scene.stageRoot, scope, timeoutMs = 2000L, getEye=scene::stageEye) { surface ->
                scene.placeDesk(surface)
            }
            scene.deskAnchor = anchor
            anchor.start()
            while (!scene.allCoreModelsLoaded) {
                delay(150)
            }
            Log.i(TAG, "STARCABIN_LIVE_READY models=${scene.loadedModelCount} stageCosmic=$startedInCosmicStage mesh=${meshScanner.meshCount()} museum=${museumKit.surfaceSummaryText()} layout=${adaptiveKit.currentProfile().layout}")
            writeQaFile(context, "live_ready.txt", "READY:${scene.loadedModelCount}")
        } else {
            scene.placeDesk(DeskSurfaceAnchor.DEFAULT_SEATED)
            while (!scene.allCoreModelsLoaded) {
                delay(150)
            }
            delay(500)
            writeQaFile(context, "qa_ready.txt", "READY:${scene.loadedModelCount}")
            writeQaFile(context, "qa_shot.txt", "ALL_DONE")
        }
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(scene) {
                detectSpatialTapGesture(context, TargetEntity.any()) { tap ->
                    val name = resolveInteractableName(tap.targetEntity)
                    if (name.isNotBlank()) scene.onEntityTapped(name)
                }
            }
            .pointerInput(scene) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { drag ->
                    val name = resolveInteractableName(drag.targetEntity)
                    if (name.isNotBlank()) {
                        val dx = with(density) { converter.dpToLength(drag.dragAmount.x.toDp(), LengthUnit.Meters) }
                        val dy = with(density) { converter.dpToLength(drag.dragAmount.y.toDp(), LengthUnit.Meters) }
                        val dz = with(density) { converter.dpToLength(drag.dragAmount.z.toDp(), LengthUnit.Meters) }
                        scene.onEntityDragged(name, dx, dy, dz)
                    }
                }
            },
    ) { content, _ ->
        scene.attachTo(
            content = content,
            leftWindowPanel = leftWindowPanel,
            rightWindowPanel = rightWindowPanel,
            recenterPanel = recenterPanel,expeditionPanel=expeditionPanel,
            glassPanels=listOf(collectionGlass,routeGlass,statusGlass,wristGlass,flightGlass),
            glassWidth=converter.dpToLength(640.dp,LengthUnit.Meters),
        )
    }
}

private fun resolveInteractableName(entity: Entity?): String {
    var cur = entity
    var depth = 0
    while (cur != null && depth < 12) {
        val n = cur.getName()
        if (n.startsWith("Interact_")) return n
        cur = cur.getParent()
        depth++
    }
    return entity?.getName().orEmpty()
}

private fun readQaProp(key: String): String =
    runCatching {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as? String).orEmpty().trim()
    }.getOrDefault("")

private fun readQaFile(context: Context, name: String): String {
    val fileVal = runCatching {
        val dir = context.getExternalFilesDir(null) ?: return@runCatching ""
        val f = File(dir, name)
        if (f.exists()) f.readText().trim() else ""
    }.getOrDefault("")
    if (fileVal.isNotEmpty()) return fileVal
    if (name == "qa_mode.txt") return readQaProp("debug.starcabin.mode")
    return ""
}

private suspend fun writeQaFile(context: Context, name: String, value: String) = withContext(Dispatchers.IO) {
    runCatching {
        val dir = context.getExternalFilesDir(null) ?: return@runCatching
        dir.mkdirs()
        File(dir, name).writeText(value)
    }
}
