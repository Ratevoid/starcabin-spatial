package com.starcabin.spatial

import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.EulerAngles
import com.starcabin.spatial.model.Cargo
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.Brightness
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Immersion
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.starcabin.spatial.audio.CabinSfx
import com.starcabin.spatial.audio.CabinSoundEngine
import com.starcabin.spatial.content.StarCabinStage
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.RadioStation
import com.starcabin.spatial.model.SectorId
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.ui.RadioLogWindowContent
import com.starcabin.spatial.ui.StarMapWindowContent
import com.starcabin.spatial.ui.TrophyVaultWindowContent

const val COSMIC_STAGE_ID = "StarCabinCosmicStage"
const val STARMAP_WINDOW_ID = "StarMapWindow"
const val STARMAP_TAG = "starcabin-starmap"
const val TROPHY_WINDOW_ID = "TrophyVaultWindow"
const val TROPHY_TAG = "starcabin-trophy-vault"
const val RADIOLOG_WINDOW_ID = "RadioLogWindow"
const val RADIOLOG_TAG = "starcabin-radiolog"

/**
 * Shared callback bridge so all 3 detached native PICO OS 6 WindowContainers can seamlessly drive
 * the live 3D Stage (3-second warp jump, airlock disembark/board, arc-teleport, Europa sonar/extract,
 * whole-room MR trophy placement & WorldAnchor saving).
 */
object StarCabinActionBridge {
    @Volatile var onInspectVolume: (() -> Unit)? = null
    @Volatile var onSalvage: (() -> Unit)? = null
    @Volatile var onRequestLaunchToggle: (() -> Unit)? = null
    @Volatile var onRequestWarpSector: ((SectorId) -> Unit)? = null
    @Volatile var onRequestAirlockToggle: (() -> Unit)? = null
    @Volatile var onRequestTeleportNext: (() -> Unit)? = null
    @Volatile var onRequestEuropaSonar: (() -> Unit)? = null
    @Volatile var onRequestEuropaExtract: (() -> Unit)? = null
    @Volatile var onRequestDysonResonance: (() -> Unit)? = null
    @Volatile var onRequestCycleRoomLayout: (() -> Unit)? = null
    @Volatile var onRequestTradeOrPlaceTrophy: ((DeskRelic) -> Unit)? = null
    @Volatile var onRequestToggleExterior: (() -> Unit)? = null
    @Volatile var onRequestRecenter: (() -> Unit)? = null
    @Volatile var onRequestRescanDesk: (() -> Unit)? = null
    @Volatile var onRequestTractorBeam: (() -> Unit)? = null
    @Volatile var onRequestToggleDetachedWindows: (() -> Unit)? = null
    @Volatile var onStationLockedAudio: ((RadioStation) -> Unit)? = null
}

fun mainApp(scope: SpatialAppScope) = with(scope) {
    // Primary Mixed-Reality Real-Home & Orbital Stage
    DefaultStage {
        PicoTheme { StarCabinStage(startedInCosmicStage = false) }
    }

    // Native PICO OS 6 Progressive Immersion Deep-Space / On-Foot Exploration Stage (0..100 + Visible real hands!)
    Stage(
        id = COSMIC_STAGE_ID,
        immersion = Immersion(default = 92, min = 0, max = 100),
        brightness = Brightness.Dark,
        upperLimbRenderMode = UpperLimbRenderMode.Visible,
    ) {
        PicoTheme { StarCabinStage(startedInCosmicStage = true) }
    }

    // True OS volume. Each eye sees a different projection of the same hull,
    // skid shadow and cutaway of the station used by the live flight.
    WindowContainer(
        id = "DockVolume", form = Form.Volumetric, enableMaterialBackground = false,
        defaultSize = WindowContainerSize(width = 840.dp,height = 840.dp,depth = 840.dp),
        placement = {
            val pilot=containers.firstOrNull { it.id==STARMAP_WINDOW_ID }
            pilot?.let { Placement.left(it,34.dp) } ?: Placement.none()
        },
    ) {
        val updates=rememberCoroutineScope()
        DisposableEffect(Unit) { onDispose { StarCabinStore.requestDockTable(false) } }
        SpatialView(modifier=Modifier.fillMaxSize()) { content,_ ->
            val root=Entity.loadSuspend("asset://models/dock_scope.glb")
            fun Entity.findPart(id:String):Entity? {
                if(getName().startsWith(id))return this
                for(c in getChildren())c.findPart(id)?.let{return it}
                return null
            }
            val hull=root.findPart("ScopeShip")?.components?.get(TransformComponent::class.java)?:return@SpatialView
            val shadow=root.findPart("ScopeFootprint")?.components?.get(TransformComponent::class.java)?:return@SpatialView
            val pier=root.findPart("ScopePier")
            val tf=root.components[TransformComponent::class.java]?:return@SpatialView
            tf.setEulerAngles(EulerAngles(24f,0f,0f))
            root.enabled=false
            content.addEntity(root)
            updates.launch {
                while(isActive){
                    val state=StarCabinStore.state.value
                    val fix=state.fix.landing
                    if(!state.dockRequested || fix?.site!=SectorId.SKYDOME_HANGAR)break
                    val p=fix.position
                    val k=(.405 / maxOf(33.0,p.z+25,2*kotlin.math.abs(p.x)+6)).toFloat()
                    val center=(p.z*.5+2.0).toFloat()*k
                    tf.setScaleVector(Vector3(k,k,k))
                    tf.setPosition(Vector3(0f,center*.406737f-.026f,-center*.913545f))
                    hull.setPosition(Vector3(p.x.toFloat(),p.y.toFloat(),p.z.toFloat()))
                    shadow.setPosition(Vector3(p.x.toFloat(),0f,p.z.toFloat()))
                    pier?.enabled=p.z>9
                    root.enabled=true
                    if(!state.dockVolumeReady)StarCabinStore.dockVolumeLoaded()
                    delay(32)
                }
                root.enabled=false
            }
        }
    }

    WindowContainer(
        id = "RecoveryVolume",
        form = Form.Volumetric,
        enableMaterialBackground = false,
        defaultSize = WindowContainerSize(width = 840.dp, height = 840.dp, depth = 840.dp),
    ) {
        val snapshot = StarCabinStore.state.collectAsState().value
        val exhibit = if (snapshot.salvageTrips > 0 && snapshot.cargo != Cargo.IN_HOLD)
            StarCabinStore.nextRelic(snapshot.salvageTrips-1) else null
        key(exhibit) {
            val scope = rememberCoroutineScope()
            SpatialView(modifier = Modifier.fillMaxSize()) { content, _ ->
                val model = Entity.loadSuspend("asset://" + (exhibit?.assetPath ?: "models/ring_planet.glb"))
                val tf = model.components[TransformComponent::class.java] ?: return@SpatialView
                val scale = when(exhibit) {
                    null -> .00040f
                    DeskRelic.VOYAGER_PROBE -> .26f
                    DeskRelic.TIME_CAPSULE -> 1.6f
                    else -> 1.23f
                }
                tf.setScaleVector(Vector3(scale,scale,scale))
                tf.setPosition(Vector3(0f,if (exhibit == null) 0f else -.08f,0f))
                content.addEntity(model)
                android.util.Log.i("StarCabinStage","EXHIBIT_VOLUME_READY ${exhibit?.name ?: "SATURN"}")
                scope.launch {
                    var angle = 0f
                    while (isActive) {
                        tf.setEulerAngles(if (exhibit == null) EulerAngles(18f,angle,-15f) else EulerAngles(0f,angle,0f))
                        angle = (angle+.36f)%360f
                        delay(32)
                    }
                }
            }
        }
    }

    // Native PICO OS 6 Planar Multi-Window 1: Galaxy Warp Map, Room-Adaptive Ship Layout & Airlock Control
    WindowContainer(
        id = STARMAP_WINDOW_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 570.dp, height = 730.dp),
        enableMaterialBackground = true,
    ) {
        DisposableEffect(Unit) {
            StarCabinStore.dockPilotVisible(true)
            onDispose { StarCabinStore.dockPilotVisible(false) }
        }
        PicoTheme {
            StarMapWindowContent(
                isDetachedOsWindow = true,
                onToggleLaunch = {
                    StarCabinActionBridge.onRequestLaunchToggle?.invoke() ?: StarCabinStore.toggleLaunch()
                },
                onSelectSector = { sec ->
                    StarCabinActionBridge.onRequestWarpSector?.invoke(sec) ?: StarCabinStore.selectSector(sec)
                },
                onToggleAirlock = {
                    StarCabinActionBridge.onRequestAirlockToggle?.invoke()
                },
                onTeleportNext = { StarCabinActionBridge.onRequestTeleportNext?.invoke() },
                onTriggerSonar = { StarCabinActionBridge.onRequestEuropaSonar?.invoke() },
                onTriggerExtract = { StarCabinActionBridge.onRequestEuropaExtract?.invoke() },
                onDysonResonance = { StarCabinActionBridge.onRequestDysonResonance?.invoke() },
                onCycleRoomLayout = { StarCabinActionBridge.onRequestCycleRoomLayout?.invoke() },
                onRecenter = { StarCabinActionBridge.onRequestRecenter?.invoke() },
                onRescanDesk = { StarCabinActionBridge.onRequestRescanDesk?.invoke() },
                onSteerNudge = { dx, dy ->
                    CabinSoundEngine.play(CabinSfx.PROP_TACTILE, pitch = 1.1f)
                    StarCabinStore.nudgeSteer(dx, dy)
                },
                onToggleDetachedWindows = { StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke() },
                onToggleExteriorView = {
                    StarCabinActionBridge.onRequestToggleExterior?.invoke() ?: StarCabinStore.toggleExteriorView()
                },
            )
        }
    }

    // Native PICO OS 6 Planar Multi-Window 2: Whole-Room MR Trophy Museum Vault & Station Exchange Counter
    WindowContainer(
        id = TROPHY_WINDOW_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 570.dp, height = 730.dp),
        enableMaterialBackground = true,
        placement = {
            val map = containers.firstOrNull { it.id == STARMAP_WINDOW_ID } ?: containers.firstOrNull { it.state.isFocused }
            map?.let { Placement.left(it, 34.dp) } ?: Placement.none()
        },
    ) {
        PicoTheme {
            TrophyVaultWindowContent(
                onTradeOrPlaceTrophy = { relic ->
                    StarCabinActionBridge.onRequestTradeOrPlaceTrophy?.invoke(relic)
                        ?: StarCabinStore.tradeOrClaimTrophy(relic)
                },
                onToggleLaunch = {
                    StarCabinActionBridge.onRequestLaunchToggle?.invoke() ?: StarCabinStore.toggleLaunch()
                },
                onCloseDetachedWindows = { StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke() },
            )
        }
    }

    // Native PICO OS 6 Planar Multi-Window 3: Everyday Shared-Space FM Radio & Focus Camp Companion
    WindowContainer(
        id = RADIOLOG_WINDOW_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 570.dp, height = 730.dp),
        enableMaterialBackground = true,
        placement = {
            val map = containers.firstOrNull { it.id == STARMAP_WINDOW_ID } ?: containers.firstOrNull { it.state.isFocused }
            map?.let { Placement.right(it, 34.dp) } ?: Placement.none()
        },
    ) {
        PicoTheme {
            RadioLogWindowContent(
                isDetachedOsWindow = true,
                onNudgeFreq = { delta ->
                    CabinSoundEngine.play(CabinSfx.RADIO_CLICK)
                    StarCabinStore.nudgeFrequency(delta)?.let { locked ->
                        StarCabinActionBridge.onStationLockedAudio?.invoke(locked)
                    }
                },
                onCycleStation = { delta ->
                    CabinSoundEngine.play(CabinSfx.RADIO_CLICK)
                    val st = StarCabinStore.cycleStation(delta)
                    StarCabinActionBridge.onStationLockedAudio?.invoke(st)
                },
                onTriggerTractor = {
                    StarCabinActionBridge.onRequestTractorBeam?.invoke() ?: StarCabinStore.onCrystalCaptured()
                },
                onTradeOrPlaceTrophy = { relic ->
                    StarCabinActionBridge.onRequestTradeOrPlaceTrophy?.invoke(relic)
                        ?: StarCabinStore.tradeOrClaimTrophy(relic)
                },
                onToggleFocus = {
                    CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                    StarCabinStore.toggleFocusTimer()
                },
                onToggleLantern = {
                    CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                    StarCabinStore.toggleLantern()
                },
                onCloseDetachedWindows = { StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke() },
            )
        }
    }
}
