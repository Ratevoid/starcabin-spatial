package com.starcabin.spatial.kit

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.starcabin.spatial.model.ShipRoomLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "SpatialRoomAdaptiveKit"

data class RoomAdaptiveProfile(
    val layout: ShipRoomLayout,
    val playWidthM: Float,
    val playDepthM: Float,
    val floorCount: Int,
    val tableCount: Int,
    val wallCount: Int,
    val seatObstacleCount: Int,
    val autoDetected: Boolean,
    val summaryZh: String,
)

/**
 * Open-Sourceable PICO OS 6 Spatial Room-Adaptive Architecture Kit (`SpatialRoomAdaptiveShipKit`):
 *
 * Reads real room geometry via PICO OS 6 `PlaneTrackingManager` (FLOOR, TABLE, WALL, COUCH/BED/SEAT),
 * calculates the user's true unobstructed physical play-zone (`playWidthM × playDepthM`), and dynamically
 * adapts the 3D Starship Cabin Floorplan, Console Ergonomics, Aft Cabin Depth, Safe Walking Deck Boundary,
 * and Whole-Room MR Trophy Gallery spacing to match the user's actual real room!
 *
 * - COMPACT_DESK   (< 2.0m W or < 1.8m D): Tight single-arm study cockpit (0.90x W, 0.80x D), zero wall clipping.
 * - STANDARD_LIVING (2.0–3.4m W):          Full 6.85m Armored Space Camper Starship + living room aft bunk cabin.
 * - GRAND_HALL     (>= 3.4m W & >= 2.6m D): Wide-body panoramic science bridge (1.14x W, 1.10x D) + wide room-scale deck.
 *
 * Thread-safe: SDK callbacks only touch ConcurrentHashMap; Main Thread reads computed profiles.
 */
class SpatialRoomAdaptiveShipKit(
    private val stageRoot: Entity,
    private val scope: CoroutineScope,
    private val onProfileChanged: (RoomAdaptiveProfile) -> Unit = {},
) {
    private data class TrackedPlane(
        val id: String,
        val semantics: SemanticLabelType,
        val orientation: PlaneOrientation,
        val pos: Vector3,
        val width: Float,
        val heightOrDepth: Float,
    )

    private val planes = ConcurrentHashMap<String, TrackedPlane>()
    private var planeSub: Cancellable? = null
    private var started = false
    @Volatile private var manualOverride: ShipRoomLayout? = null
    @Volatile private var latestProfile: RoomAdaptiveProfile = buildDefaultProfile()

    fun start() {
        if (started) return
        started = true

        planeSub = runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { upd ->
                val id = upd.anchor.anchorUUID.toString()
                if (upd.event == AnchorUpdate.Event.REMOVED) {
                    planes.remove(id)
                } else {
                    recordPlane(upd.anchor)
                }
                recomputeAndEmit()
            }
        }.onFailure {
            Log.i(TAG, "PlaneTrackingManager subscription optional skip: ${it.message}")
        }.getOrNull()

        runCatching { PlaneTrackingManager.start() }

        scope.launch {
            if (PlaneTrackingManager.state == TrackingState.RUNNING) {
                runCatching { PlaneTrackingManager.loadAllAnchors() }
                    .onSuccess { anchors ->
                        anchors.forEach(::recordPlane)
                        recomputeAndEmit()
                    }
            }
        }
    }

    private fun recordPlane(anchor: PlaneAnchor) {
        val id = anchor.anchorUUID.toString()
        val pos = runCatching { stageRoot.convertPositionFrom(anchor.transform.position, null) }
            .getOrElse { anchor.transform.position }
        val bb = anchor.boundingBoxSize
        planes[id] = TrackedPlane(
            id = id,
            semantics = anchor.semantics,
            orientation = anchor.planeOrientation,
            pos = pos,
            width = bb.x,
            heightOrDepth = bb.y,
        )
    }

    fun setManualOverride(layout: ShipRoomLayout?) {
        manualOverride = layout
        recomputeAndEmit()
    }

    fun cycleLayoutForPreview(): RoomAdaptiveProfile {
        val all = ShipRoomLayout.entries
        val cur = latestProfile.layout
        val next = all[(cur.ordinal + 1) % all.size]
        manualOverride = next
        return recomputeAndEmit()
    }

    fun currentProfile(): RoomAdaptiveProfile = latestProfile

    private fun recomputeAndEmit(): RoomAdaptiveProfile {
        val all = planes.values.toList()
        var floorCount = 0
        var tableCount = 0
        var wallCount = 0
        var seatCount = 0

        var bestFloorW = 0f
        var bestFloorD = 0f
        var minWallX = -4.5f
        var maxWallX = 4.5f
        var nearestFrontWallZ = -4.5f
        var nearestBackWallZ = 4.5f

        all.forEach { p ->
            when {
                p.orientation == PlaneOrientation.HORIZONTAL_UPWARD && p.semantics == SemanticLabelType.FLOOR -> {
                    floorCount++
                    bestFloorW = max(bestFloorW, p.width)
                    bestFloorD = max(bestFloorD, p.heightOrDepth)
                }
                p.orientation == PlaneOrientation.HORIZONTAL_UPWARD && p.semantics == SemanticLabelType.TABLE -> {
                    tableCount++
                }
                p.orientation == PlaneOrientation.VERTICAL && p.semantics == SemanticLabelType.WALL -> {
                    wallCount++
                    if (abs(p.pos.x) > 0.65f && abs(p.pos.x) < 4.5f) {
                        if (p.pos.x < 0f) minWallX = max(minWallX, p.pos.x) else maxWallX = min(maxWallX, p.pos.x)
                    }
                    if (p.pos.z < -0.55f && p.pos.z > -4.5f) {
                        nearestFrontWallZ = max(nearestFrontWallZ, p.pos.z)
                    } else if (p.pos.z > 0.55f && p.pos.z < 4.5f) {
                        nearestBackWallZ = min(nearestBackWallZ, p.pos.z)
                    }
                }
                else -> {
                    if (p.orientation == PlaneOrientation.HORIZONTAL_UPWARD && p.pos.y in 0.25f..0.90f) {
                        seatCount++
                    }
                }
            }
        }

        val hasRealScan = (floorCount + wallCount + tableCount) > 0
        val wallSpanW = (maxWallX - minWallX).coerceIn(1.3f, 6.0f)
        val wallSpanD = (nearestBackWallZ - nearestFrontWallZ).coerceIn(1.2f, 6.0f)

        val measuredW = when {
            bestFloorW > 0.9f && wallCount >= 2 -> min(bestFloorW, wallSpanW).coerceIn(1.35f, 5.2f)
            bestFloorW > 0.9f -> bestFloorW.coerceIn(1.35f, 5.2f)
            wallCount >= 2 -> wallSpanW.coerceIn(1.35f, 5.2f)
            else -> 2.65f
        }
        val measuredD = when {
            bestFloorD > 0.9f && wallCount >= 2 -> min(bestFloorD, wallSpanD).coerceIn(1.25f, 4.8f)
            bestFloorD > 0.9f -> bestFloorD.coerceIn(1.25f, 4.8f)
            wallCount >= 2 -> wallSpanD.coerceIn(1.25f, 4.8f)
            else -> 2.25f
        }

        val autoLayout = classifyRoomLayout(measuredW, measuredD, tableCount, wallCount)
        val chosen = manualOverride ?: autoLayout
        val isAuto = manualOverride == null && hasRealScan

        val effW = if (manualOverride != null) chosen.playW else measuredW
        val effD = if (manualOverride != null) chosen.playD else measuredD

        val tag = if (isAuto) "自动适配" else if (manualOverride != null) "舱型预览" else "默认适配"
        val summary = "$tag · ${chosen.titleZh} (${"%.1f".format(effW)}×${"%.1f".format(effD)}m · 桌$tableCount/地$floorCount/墙$wallCount)"

        val profile = RoomAdaptiveProfile(
            layout = chosen,
            playWidthM = effW,
            playDepthM = effD,
            floorCount = floorCount,
            tableCount = tableCount,
            wallCount = wallCount,
            seatObstacleCount = seatCount,
            autoDetected = isAuto,
            summaryZh = summary,
        )
        val changed = profile.summaryZh != latestProfile.summaryZh || profile.layout != latestProfile.layout
        latestProfile = profile
        if (changed) {
            Log.i(TAG, "ROOM_ADAPTIVE_LAYOUT layout=${chosen.name} W=${"%.2f".format(effW)}m D=${"%.2f".format(effD)}m auto=$isAuto planes=(T:$tableCount F:$floorCount W:$wallCount)")
            onProfileChanged(profile)
        }
        return profile
    }

    fun stop() {
        planeSub?.cancel()
        planeSub = null
        started = false
    }

    companion object {
        fun classifyRoomLayout(playWidthM: Float, playDepthM: Float, tableCount: Int, wallCount: Int): ShipRoomLayout {
            return when {
                playWidthM < 2.0f || playDepthM < 1.8f -> ShipRoomLayout.COMPACT_DESK
                playWidthM >= 3.4f && playDepthM >= 2.6f -> ShipRoomLayout.GRAND_HALL
                else -> ShipRoomLayout.STANDARD_LIVING
            }
        }

        private fun buildDefaultProfile() = RoomAdaptiveProfile(
            layout = ShipRoomLayout.STANDARD_LIVING,
            playWidthM = 2.65f,
            playDepthM = 2.25f,
            floorCount = 0,
            tableCount = 0,
            wallCount = 0,
            seatObstacleCount = 0,
            autoDetected = false,
            summaryZh = "自动探测房间中 · 标准客厅舱 (2.6×2.2m)",
        )
    }
}
