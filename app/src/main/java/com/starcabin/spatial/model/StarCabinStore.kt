package com.starcabin.spatial.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.roundToInt

object StarCabinStore {
    private val _state = MutableStateFlow(CabinState())
    val state: StateFlow<CabinState> = _state.asStateFlow()

    val busy get() = state.value.run { transmitting || hauling || warpActive }
    fun ready(value: Boolean) = _state.update { it.copy(sceneReady = value) }
    fun charge(level: Int) = _state.update { it.copy(charge = level.coerceIn(0,100)) }
    fun transmitting(active: Boolean) = _state.update { it.copy(transmitting = active, charge = 0) }

    fun beginHaul(): Boolean {
        val c = state.value
        if (busy || c.cargo != Cargo.FREE) return false
        if (c.mode != CabinMode.MR_DESK) return false
        _state.update { it.copy(hauling = true, roomSky = false, bannerText = "锁扣已释放 · 正在收回货箱") }
        return true
    }
    fun finishHaul() = _state.update {
        if (!it.hauling) it else it.copy(hauling = false, cargo = Cargo.IN_HOLD,
            bannerText = "已放上桌面 · 打开货箱")
    }
    fun nextRelic(trip: Int) = listOf(DeskRelic.VOYAGER_PROBE, DeskRelic.MINI_PHONOGRAPH,
        DeskRelic.TIME_CAPSULE, DeskRelic.STATION_HOLO)[trip % 4]
    private fun CabinState.reveal(): CabinState {
        val prize = nextRelic(salvageTrips)
        return copy(cargo = Cargo.OPEN, salvageTrips = salvageTrips + 1,
            collectedRelics = collectedRelics + prize, homePlacedRelics = homePlacedRelics + prize,
            score = score + 350, crystalCount = crystalCount + 2,
            inspectedRelic = prize, bannerText = "发现 ${prize.shortZh}  +2 晶石")
    }

    fun openOnShelf(): Boolean {
        val c = state.value
        if (busy || c.mode != CabinMode.SPACE_CRUISE || c.explorationMode != ExplorationMode.WRECK || c.fix.near!=SectorId.SATURN_RINGS ||
            c.onFootWaypointIndex != 1 || c.cargo == Cargo.OPEN) return false
        return _state.compareAndSet(c,c.reveal())
    }

    fun openOrPack(): Boolean {
        val c = state.value
        if (busy || c.mode != CabinMode.MR_DESK || c.cargo == Cargo.FREE) return false
        return _state.compareAndSet(c, if (c.cargo == Cargo.OPEN) c.copy(cargo = Cargo.FREE, inspectedRelic = null,
            bannerText = "展品已归档 · 下一批货物已到达") else c.reveal())
    }
    fun restoreRecovery(trips: Int, pending: Boolean, credits: Int = 3, savedScore: Int = 0, extras: Set<DeskRelic> = emptySet(), placed: Set<DeskRelic>? = null) {
        val count = trips.coerceAtLeast(0)
        val saved = (0 until minOf(count,4)).map(::nextRelic)
        _state.update { it.copy(salvageTrips = count, cargo = if (pending) Cargo.IN_HOLD else Cargo.FREE,
            score = savedScore, crystalCount = credits,
            collectedRelics = it.collectedRelics + saved + extras, homePlacedRelics = placed ?: (it.homePlacedRelics + saved)) }
    }

    fun setMode(mode: CabinMode, banner: String? = null) {
        FlightChart.setJets()
        _state.update { cur ->
            val launch = mode == CabinMode.SPACE_CRUISE
            cur.copy(
                mode = mode, dockRequested = false, dockVolumeReady = false,
                roomSky = false, roomUnmapped = false,
                explorationMode = if (launch) cur.explorationMode else ExplorationMode.IN_COCKPIT,
                launchProgress = if (launch) cur.launchProgress.coerceAtLeast(0.05f) else 0.0f,
                exteriorView = if (launch) cur.exteriorView else false,
                throttle = 0f, steerX=0f, steerY=0f, warpActive = false, warpProgress=0f,
                fix=if(launch)cur.fix else cur.fix.copy(speed=0.0,closing=0.0,guided=false,avoiding=false),
                speedKms = if(launch)cur.speedKms else 0f,
                asteroidWarning = if (launch) cur.asteroidWarning else false,
                bannerText = banner ?: if (launch) {
                    "驾驶舱就绪 · ${cur.fix.near?.titleZh ?: "深空"}"
                } else {
                    "已回到真实家园 · 全屋MR博物馆（可把战利品自由摆放到真实桌面、地板与墙面！）"
                },
            )
        }
    }

    fun toggleLaunch(): CabinMode {
        val next = if (_state.value.mode == CabinMode.MR_DESK) CabinMode.SPACE_CRUISE else CabinMode.MR_DESK
        setMode(next)
        return next
    }

    fun updateLaunchProgress(progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        if (abs(_state.value.launchProgress - p) < 0.01f && p != 0f && p != 1f) return
        _state.update { it.copy(launchProgress = p) }
    }

    // The simulation is the only source of position, sector entry and tachometer data.
    internal fun publishFlight(sim:WorldFlight){
        val fix=sim.fix()
        _state.update{ cur ->
            val stopped=sim.pinnedArrival
            val docking=cur.dockRequested && fix.landing?.site==SectorId.SKYDOME_HANGAR &&
                cur.mode==CabinMode.SPACE_CRUISE && cur.explorationMode==ExplorationMode.IN_COCKPIT
            cur.copy(fix=fix,sector=fix.near?:cur.sector,
                dockRequested=docking,dockVolumeReady=docking&&cur.dockVolumeReady,
                exteriorView=cur.exteriorView&&fix.landing==null,
                explorationMode=if(fix.landing!=null&&cur.exteriorView)ExplorationMode.IN_COCKPIT else cur.explorationMode,
                speedKms=(fix.speed/1000).toFloat(),distanceKm=(fix.metres/1000).toFloat(),
                throttle=if(stopped!=null||fix.landing?.parked==true)0f else cur.throttle,
                dockNotice=if(fix.landing?.parked==true)cur.dockNotice else "",
                warpActive=sim.jump,warpProgress=if(sim.jump)(1.0-sim.range()/sim.startRange).toFloat().coerceIn(0f,1f) else 0f,
                bannerText=if(stopped==SectorId.EUROPA_CANYON)"进入欧罗巴近地轨道" else if(stopped!=null)"已进入 ${stopped.titleZh} 引导区，正在制动" else cur.bannerText)
        }
    }
    fun setThrottle(level: Float) {
        val stateNow=state.value
        if (stateNow.hauling||stateNow.transmitting||stateNow.explorationMode !in listOf(ExplorationMode.IN_COCKPIT, ExplorationMode.EXTERIOR_ORBIT))return
        val t = if(stateNow.mode==CabinMode.SPACE_CRUISE && stateNow.fix.landing?.parked==true)0f else level.coerceIn(0f, 1f)
        _state.update { cur ->
            val launch=cur.mode==CabinMode.MR_DESK && t>=.16f
            cur.copy(mode=if(launch)CabinMode.SPACE_CRUISE else cur.mode,
                launchProgress=if(launch).05f else cur.launchProgress,throttle=t,
                bannerText=if(t==0f)"收回推杆 · 制动" else "引擎推力 ${(t*100).toInt()}%")
        }
    }

    fun nudgeSteer(dx: Float, dy: Float) {
        _state.update { cur ->
            cur.copy(
                steerX = (cur.steerX + dx).coerceIn(-1f, 1f),
                steerY = (cur.steerY + dy).coerceIn(-1f, 1f),
            )
        }
    }

    fun setSteer(x: Float, y: Float) {
        val cx = x.coerceIn(-1f, 1f)
        val cy = y.coerceIn(-1f, 1f)
        val cur = _state.value
        if (cur.steerX == cx && cur.steerY == cy) return
        _state.update { it.copy(steerX = cx, steerY = cy) }
    }

    internal fun centerStick(dt:Float){
        if(dt<=0f || !dt.isFinite())return
        val s=state.value
        if(s.steerX==0f && s.steerY==0f)return
        val k=kotlin.math.exp(-14f*dt)
        fun axis(v:Float)=if(abs(v*k)<.002f)0f else v*k
        setSteer(axis(s.steerX),axis(s.steerY))
    }

    fun selectSector(sector: SectorId) {
        if(state.value.canPlot())FlightChart.order(Drive.CRUISE,sector)
    }

    fun updateRoomAdaptiveProfile(layout: ShipRoomLayout, autoDetected: Boolean, dimsLabel: String) {
        _state.update { cur ->
            cur.copy(
                roomLayout = layout,
                roomLayoutAutoDetected = autoDetected,
                roomDimensionsLabel = dimsLabel,
            )
        }
    }

    fun toggleUiCollapsed(): Boolean {
        var next = false
        _state.update { cur ->
            next = !cur.uiCompactCollapsed
            cur.copy(
                uiCompactCollapsed = next,
                bannerText = if (next) "已折叠手边面板 · 畅享 100% 无遮挡深空视野" else "已展开近距高清面板",
            )
        }
        return next
    }

    // Radio pulses are cosmetic. Only physical discoveries award progress.
    internal fun recordCourt(c:DreamGarden){
        val percent=when{c.bloom->100;c.linked->50;else->0}
        val relic=DeskRelic.STARCHART_PLAQUE
        _state.update { s->
            if(s.explorationMode!=ExplorationMode.ON_FOOT_COURT)return@update s
            val award=c.archive&&relic !in s.collectedRelics
            val complete=c.bloom&&!s.dysonRingsAligned
            if(!award&&!complete&&s.dysonAlignmentPct>=percent)return@update s
            s.copy(dysonAlignmentPct=maxOf(s.dysonAlignmentPct,percent),
                dysonRingsAligned=s.dysonRingsAligned||complete,
                crystalCount=s.crystalCount+if(complete)2 else 0,
                score=s.score+if(complete)500 else 0,
                collectedRelics=if(award)s.collectedRelics+relic else s.collectedRelics,
                homePlacedRelics=if(award)s.homePlacedRelics+relic else s.homePlacedRelics,
                bannerText=if(award)"星图已留在生活舱" else if(complete)"它记住了你的动作" else s.bannerText)
        }
    }

    fun cycleSector(): SectorId {
        val all = SectorId.entries
        val next = all[(_state.value.sector.ordinal + 1) % all.size]
        selectSector(next)
        return next
    }

    /**
     * Open rear airlock door to step ON FOOT onto Skydome VII Space Station Hangar or Europa-IX Ice Surface,
     * OR board back into the 6.85m Armored Space Camper cockpit!
     */
    fun toggleAirlockDisembark(): ExplorationMode {
        var nextExp = ExplorationMode.IN_COCKPIT
        _state.update { cur ->
            val currentlyOnFoot = cur.explorationMode == ExplorationMode.ON_FOOT_COURT || cur.explorationMode == ExplorationMode.WRECK || cur.explorationMode == ExplorationMode.ON_FOOT_HANGAR ||
                cur.explorationMode == ExplorationMode.ON_FOOT_EUROPA
            if (currentlyOnFoot) {
                nextExp = ExplorationMode.IN_COCKPIT
                cur.copy(
                    cargo = if (cur.cargo == Cargo.OPEN) Cargo.FREE else cur.cargo,
                    inspectedRelic = null,
                    mode = CabinMode.SPACE_CRUISE,
                    explorationMode = ExplorationMode.IN_COCKPIT,
                    exteriorView = false,
                    sonarActive = false,
                    speedKms = 0f,
                    bannerText = "星尘重组完成 · 已回到驾驶座",
                )
            } else {
                if(cur.fix.speed>.10 || cur.throttle>0f || cur.warpActive || cur.fix.guided)return@update cur
                if (cur.fix.near?.canDisembark==true && cur.fix.landing?.parked!=true)return@update cur
                if (cur.fix.landing?.parked!=true) {
                    nextExp = ExplorationMode.WRECK
                    return@update cur.copy(mode = CabinMode.SPACE_CRUISE, explorationMode = nextExp,
                        cargo = if (cur.cargo == Cargo.OPEN) Cargo.FREE else cur.cargo, inspectedRelic = null,
                        exteriorView = false, asteroidWarning = false, speedKms = 0f,
                        steerX = 0f, steerY = 0f, onFootWaypointIndex = 0, onFootWaypointLabel = "飞船舷侧",
                        bannerText = "已出舱 · 左手捏住后拉可漂行，松手减速")
                }
                val targetSector = cur.fix.landing.site
                nextExp = if(targetSector==SectorId.BLACKHOLE_RUIN) ExplorationMode.ON_FOOT_COURT else if (targetSector == SectorId.SKYDOME_HANGAR) {
                    ExplorationMode.ON_FOOT_HANGAR
                } else {
                    ExplorationMode.ON_FOOT_EUROPA
                }
                val wpLabel = if(nextExp==ExplorationMode.ON_FOOT_COURT)"蝶梦庭" else if (nextExp == ExplorationMode.ON_FOOT_HANGAR) "BAY-07 飞船登船梯旁" else "欧罗巴 · 飞船舷侧"
                cur.copy(
                    mode = CabinMode.SPACE_CRUISE,
                    sector = targetSector,
                    dockRequested=false, dockVolumeReady=false, dockNotice="",
                    explorationMode = nextExp,
                    exteriorView = false,
                    speedKms = 0f,
                    asteroidWarning = false,
                    onFootWaypointIndex = 0,
                    onFootWaypointLabel = wpLabel,
                    bannerText = if(nextExp==ExplorationMode.ON_FOOT_COURT)"已踏上蝶梦庭甲板" else if (nextExp == ExplorationMode.ON_FOOT_HANGAR) {
                        "已到天穹 VII 甲板，步行靠近交易台"
                    } else {
                        "已踏上欧罗巴 · 左手捏合后拉行走，握紧攀坡"
                    },
                )
            }
        }
        return nextExp
    }


    fun setOnFootWaypoint(index: Int, label: String) {
        _state.update {
            it.copy(
                onFootWaypointIndex = index,
                onFootWaypointLabel = label,
                bannerText = if(it.explorationMode==ExplorationMode.WRECK)"舱外 · $label" else "步行 · $label",
            )
        }
    }

    fun triggerEuropaSonar() {
        _state.update {
            it.copy(
                sonarActive = true,
                score = it.score + 60,
                bannerText = "腕表声呐脉冲已发射！雪地裂缝亮起发光极光晶簇与远古琥珀矿点，快用采掘器拔出带回家！",
            )
        }
    }

    /**
     * On-foot extraction on Europa-IX: unlocks AURORA_CLUSTER (and VOYAGER_PROBE on 2nd find) & auto-places in home museum!
     */
    fun onEuropaRelicExtracted(): DeskRelic? {
        var unlocked: DeskRelic? = null
        _state.update { cur ->
            val order = listOf(DeskRelic.AURORA_CLUSTER, DeskRelic.VOYAGER_PROBE, DeskRelic.TIME_CAPSULE)
            val pick = order.firstOrNull { it !in cur.collectedRelics }
            unlocked = pick
            val nextOwned = if (pick != null) cur.collectedRelics + pick else cur.collectedRelics
            val nextPlaced = if (pick != null) cur.homePlacedRelics + pick else cur.homePlacedRelics
            cur.copy(
                crystalCount = cur.crystalCount + 1,
                europaExtractedCount = cur.europaExtractedCount + 1,
                score = cur.score + 350,
                collectedRelics = nextOwned,
                homePlacedRelics = nextPlaced,
                inspectedRelic = pick ?: cur.inspectedRelic,
                bannerText = if (pick != null) {
                    "重力采掘成功！获得异星珍品【${pick.titleZh}】（回家可摆放到真实${pick.surfaceKind.titleZh}！）"
                } else {
                    "采掘到高纯度极光星晶 +1（可回天穹空间站交易台兑换稀有展品！）"
                },
            )
        }
        return unlocked
    }

    /**
     * Station Exchange Counter trade (Skydome VII): unlocks STATION_HOLO, STARCHART_PLAQUE, VOYAGER_PROBE, MINI_PHONOGRAPH!
     */
    fun tradeOrClaimTrophy(relic: DeskRelic): Boolean {
        var success = false
        _state.update { cur ->
            if (relic in cur.collectedRelics) {
                success = true
                return@update cur.copy(
                    inspectedRelic = relic,
                    homePlacedRelics = cur.homePlacedRelics + relic,
                    bannerText = "已选中【${relic.titleZh}】，已安排陈列于真实家园【${relic.surfaceKind.titleZh}】！",
                )
            }
            val cost = relic.tradeCost
            if (cur.crystalCount < cost) {
                return@update cur.copy(
                    bannerText = "星尘晶石不足（需 $cost 颗，当前 ${cur.crystalCount} 颗），去土星环或欧罗巴冰星采一颗即可兑换！",
                )
            }
            success = true
            cur.copy(
                crystalCount = (cur.crystalCount - cost).coerceAtLeast(0),
                score = cur.score + 400,
                collectedRelics = cur.collectedRelics + relic,
                homePlacedRelics = cur.homePlacedRelics + relic,
                inspectedRelic = relic,
                bannerText = "空间站交易成功！获得【${relic.titleZh}】——返回真实家园将自动锚定到你的真实${relic.surfaceKind.titleZh}！",
            )
        }
        return success
    }

    fun toggleHomePlacement(relic: DeskRelic): Boolean {
        var nowPlaced = false
        _state.update { cur ->
            if (relic !in cur.collectedRelics) return@update cur
            val already = relic in cur.homePlacedRelics
            nowPlaced = !already
            val nextSet = if (already) cur.homePlacedRelics - relic else cur.homePlacedRelics + relic
            cur.copy(
                homePlacedRelics = nextSet,
                inspectedRelic = relic,
                bannerText = if (nowPlaced) {
                    "已将【${relic.titleZh}】锚定摆放到真实家园【${relic.surfaceKind.titleZh}】！"
                } else {
                    "已将【${relic.titleZh}】收回归位进星际陈列箱"
                },
            )
        }
        return nowPlaced
    }

    fun tuneFrequency(freqMhz: Float): RadioStation? {
        val clamped = ((freqMhz.coerceIn(88.0f, 108.0f) * 10f).roundToInt() / 10f)
        val prevLocked = _state.value.lockedStation
        val nearest = RadioStation.entries.minByOrNull { abs(it.freqMhz - clamped) } ?: RadioStation.LOFI_RING
        val delta = abs(nearest.freqMhz - clamped)
        val strength = (1.0f - delta / 1.4f).coerceIn(0.08f, 1.0f)
        val locked = if (delta <= 0.55f) nearest else null
        var newlyLocked: RadioStation? = null
        if (locked != null && locked != prevLocked) {
            newlyLocked = locked
        }

        _state.update { cur ->
            val autoFocus = cur.focusRunning || locked == RadioStation.RAIN_FOCUS
            val msg = when {
                locked == RadioStation.DEEP_SPACE_ARRAY -> "信号锁定 FM 94.2 · 已接收深空探测器的轨道数据"
                locked == RadioStation.CAMPER_BEACON -> "信号锁定 FM 101.6 · 已锁定天穹 VII 号空间站信标"
                locked == RadioStation.RAIN_FOCUS -> "信号锁定 FM 106.8 · 舷窗微雨白噪与 25:00 专注露营已开启"
                locked != null -> "信号锁定 FM ${locked.freqMhz} · ${locked.titleZh}"
                else -> "搜频中 FM $clamped MHz · 沙沙白噪（目标 88.4 / 94.2 / 101.6 / 106.8）"
            }
            cur.copy(
                radioFreqMhz = clamped,
                signalStrength = strength,
                lockedStation = locked,
                station = locked ?: cur.station,
                focusRunning = autoFocus,
                bannerText = msg,
            )
        }
        return newlyLocked
    }

    fun nudgeFrequency(deltaMhz: Float): RadioStation? = tuneFrequency(_state.value.radioFreqMhz + deltaMhz)
    fun tuneStation(station: RadioStation): RadioStation? = tuneFrequency(station.freqMhz)

    fun cycleStation(delta: Int = 1): RadioStation {
        val all = RadioStation.entries
        val nextIdx = ((_state.value.station.ordinal + delta) % all.size + all.size) % all.size
        val next = all[nextIdx]
        tuneFrequency(next.freqMhz)
        return next
    }

    fun onDeepSpaceTelemetrySynced(): Int {
        var count = 0
        _state.update { cur ->
            count = cur.deepSpaceTelemetryCount + 1
            val unlockVoyager = DeskRelic.VOYAGER_PROBE !in cur.collectedRelics
            val nextRelics = if (unlockVoyager) cur.collectedRelics + DeskRelic.VOYAGER_PROBE else cur.collectedRelics
            val nextHome = if (unlockVoyager) cur.homePlacedRelics + DeskRelic.VOYAGER_PROBE else cur.homePlacedRelics
            cur.copy(
                deepSpaceTelemetryCount = count,
                score = cur.score + 200,
                collectedRelics = nextRelics,
                homePlacedRelics = nextHome,
                bannerText = if (unlockVoyager) {
                    "深空射电遥测同步成功！解锁客厅地板典藏【旅行者号深空探测器 1:4 展台】——回家即可在地板陈列！"
                } else {
                    "深空探测阵列已完成第 $count 次轨道数据同步"
                },
            )
        }
        return count
    }

    fun onCrystalCaptured(): DeskRelic? {
        var unlocked: DeskRelic? = null
        _state.update { cur ->
            val nextCount = cur.crystalCount + 1
            val spaceOrder = listOf(
                DeskRelic.TIME_CAPSULE,
                DeskRelic.MINI_PHONOGRAPH,
                DeskRelic.STATION_HOLO,
                DeskRelic.AURORA_CLUSTER,
                DeskRelic.VOYAGER_PROBE,
                DeskRelic.STARCHART_PLAQUE,
            )
            val missing = spaceOrder.firstOrNull { it !in cur.collectedRelics }
            unlocked = missing
            val nextRelics = if (missing != null) cur.collectedRelics + missing else cur.collectedRelics
            val nextPlaced = if (missing != null) cur.homePlacedRelics + missing else cur.homePlacedRelics
            cur.copy(
                crystalCount = nextCount,
                score = cur.score + if (missing != null) 300 else 100,
                collectedRelics = nextRelics,
                homePlacedRelics = nextPlaced,
                inspectedRelic = missing ?: cur.inspectedRelic,
                shieldPct = (cur.shieldPct + 15).coerceAtMost(100),
                tractorTargetLabel = null,
                bannerText = if (missing != null) {
                    "牵引捕获成功！解锁全屋展品【${missing.titleZh}】（${missing.surfaceKind.titleZh}锚点已就绪）"
                } else {
                    "牵引捕获星尘晶石 +1（累计 $nextCount 颗 · 护盾充能 +15%！）"
                },
            )
        }
        return unlocked
    }

    fun setTractorTargetLabel(label: String?) {
        if (_state.value.tractorTargetLabel == label) return
        _state.update { it.copy(tractorTargetLabel = label) }
    }

    fun inspectRelic(relic: DeskRelic?) {
        _state.update { cur ->
            val togglePhono = if (relic == DeskRelic.MINI_PHONOGRAPH) !cur.phonographPlaying else cur.phonographPlaying
            cur.copy(
                inspectedRelic = relic,
                phonographPlaying = togglePhono,
                bannerText = relic?.let { "【${it.titleZh}】${it.storyZh}" } ?: cur.bannerText,
            )
        }
    }

    fun toggleEdison(){
        _state.update { it.copy(edisonLit=!it.edisonLit,bannerText=if(it.edisonLit)"舱灯关闭" else "舱灯开启") }
    }

    fun toggleLantern(): Boolean {
        var nowLit = true
        _state.update { cur ->
            nowLit = !cur.lanternLit
            cur.copy(
                lanternLit = nowLit,
                bannerText = if (nowLit) "黄铜煤油露营灯已点亮 · 2700K 暖光" else "煤油灯已调暗 · 专注凝望深空星云",
            )
        }
        return nowLit
    }

    fun toggleFocusTimer() {
        _state.update { cur ->
            val running = !cur.focusRunning
            val secs = if (cur.focusSecondsLeft <= 0) 25 * 60 else cur.focusSecondsLeft
            cur.copy(
                focusRunning = running,
                focusSecondsLeft = secs,
                bannerText = if (running) "25 分钟星际露营专注计时已开启（完成即奖稀有星尘）" else "专注露营计时已暂停",
            )
        }
    }

    fun tickOneSecond() {
        _state.update { cur ->
            val nextFocus = if (cur.focusRunning && cur.focusSecondsLeft > 0) cur.focusSecondsLeft - 1 else cur.focusSecondsLeft
            val finishedNow = cur.focusRunning && cur.focusSecondsLeft > 0 && nextFocus == 0
            val stillRunning = cur.focusRunning && nextFocus > 0
            val nextShield = if (cur.mode == CabinMode.SPACE_CRUISE && cur.shieldPct < 100) (cur.shieldPct + 1).coerceAtMost(100) else cur.shieldPct
            cur.copy(
                focusSecondsLeft = nextFocus,
                focusRunning = stillRunning,
                shieldPct = nextShield,
                crystalCount = if (finishedNow) cur.crystalCount + 2 else cur.crystalCount,
                bannerText = if (finishedNow) "专注露营完成！奖励 2 颗星尘晶石，快去空间站换新展品！" else cur.bannerText,
            )
        }
    }

    fun setAsteroidWarning(warning: Boolean) {
        if (_state.value.asteroidWarning == warning) return
        _state.update { cur ->
            cur.copy(
                asteroidWarning = warning,
                bannerText = if (warning) "⚠ 前方晶脉陨石逼近船头！快推右摇杆避让！" else cur.bannerText,
            )
        }
    }

    fun onAsteroidDodged(nearMiss: Boolean = false) {
        _state.update { cur ->
            val nextStreak = cur.dodgeStreak + 1
            val bonus = if (nearMiss) 80 + nextStreak * 15 else 25
            cur.copy(
                dodgeStreak = nextStreak,
                bestDodgeStreak = maxOf(cur.bestDodgeStreak, nextStreak),
                score = cur.score + bonus,
                asteroidWarning = false,
                bannerText = if (nearMiss) "极限擦边闪避！连躲 x$nextStreak（+$bonus 探索分）" else cur.bannerText,
            )
        }
    }

    fun onAsteroidGrazed() {
        _state.update { cur ->
            cur.copy(
                shieldPct = (cur.shieldPct - 15).coerceAtLeast(20),
                dodgeStreak = 0,
                asteroidWarning = false,
                bannerText = "💥 冰陨石被护盾反弹（-15%）！推右摇杆避让，捕捞晶石可充能",
            )
        }
    }

    fun setDeskDetected(detected: Boolean, note:String) {
        _state.update { it.copy(deskDetected = detected, fitNote=note) }
    }

    fun toggleRoomSky() {
        _state.update { s ->
            if(s.mode!=CabinMode.MR_DESK || busy || s.cargo!=Cargo.FREE) s
            else s.copy(roomSky=!s.roomSky,roomUnmapped=false)
        }
    }
    fun closeRoomSky(missing:Boolean) {
        _state.update { it.copy(roomSky=false,roomUnmapped=missing) }
    }

    fun setRoomMeshCount(count: Int) {
        if (_state.value.roomMeshCount == count) return
        _state.update { it.copy(roomMeshCount = count) }
    }

    fun setRealHomeSurfaceSummary(summary: String) {
        if (_state.value.realHomeSurfaceSummary == summary) return
        _state.update { it.copy(realHomeSurfaceSummary = summary) }
    }

    fun setOsImmersionLevel(level: Int) {
        _state.update { it.copy(osImmersionLevel = level.coerceIn(0, 100)) }
    }

    fun setOsProgressiveStageActive(active: Boolean) {
        _state.update { it.copy(osProgressiveStageActive = active) }
    }

    // Presentation only. No modification to the flight fix, gear or active jets.
    fun requestDockTable(open:Boolean) {
        _state.update { cur ->
            val allowed=open && cur.mode==CabinMode.SPACE_CRUISE &&
                cur.explorationMode==ExplorationMode.IN_COCKPIT && !cur.transmitting &&
                cur.fix.landing?.site==SectorId.SKYDOME_HANGAR
            cur.copy(dockRequested=allowed,dockVolumeReady=allowed&&cur.dockVolumeReady)
        }
    }
    fun dockNotice(text:String) = _state.update { it.copy(dockNotice=text) }
    fun dockVolumeLoaded() = _state.update { it.copy(dockVolumeReady=it.dockRequested) }
    fun dockPilotVisible(visible:Boolean) = _state.update { it.copy(dockPilotReady=visible) }

    fun setDetachedWindowsOpen(open: Boolean) {
        _state.update { it.copy(detachedWindowsOpen = open) }
    }

    fun toggleExteriorView(): Boolean {
        if (busy || state.value.explorationMode !in listOf(ExplorationMode.IN_COCKPIT,ExplorationMode.EXTERIOR_ORBIT) || state.value.fix.landing!=null) return state.value.exteriorView
        var nextExt = false
        _state.update { cur ->
            nextExt = !cur.exteriorView
            cur.copy(
                mode = if (nextExt) CabinMode.SPACE_CRUISE else cur.mode,
                explorationMode = if (nextExt) ExplorationMode.EXTERIOR_ORBIT else ExplorationMode.IN_COCKPIT,
                launchProgress = if (nextExt) 1.0f else cur.launchProgress,
                exteriorView = nextExt,
                bannerText = if (nextExt) {
                    "已切换外部飞船巡航视角 · 360° 检视 6.85 米装甲露营飞船"
                } else {
                    "已返回飞船尖鼻驾驶座"
                },
            )
        }
        return nextExt
    }

    fun rescueLine(line:String) {
        if(_state.value.rescueLine!=line)_state.update{it.copy(rescueLine=line)}
    }

    fun setGateHint(hint:String) {
        if (_state.value.gateHint!=hint) _state.update { it.copy(gateHint=hint) }
    }
    fun setHandPinchStatus(status: String) {
        if (_state.value.handPinchStatus == status) return
        _state.update { it.copy(handPinchStatus = status) }
    }

    fun setMuted(muted: Boolean) {
        _state.update { it.copy(muted = muted) }
    }

    fun qaConfigureShot(
        mode: CabinMode,
        sector: SectorId,
        allRelics: Boolean = false,
    ) {
        val matchedStation = RadioStation.entries.minByOrNull { abs(it.freqMhz - sector.targetFreqMhz) }
            ?: RadioStation.LOFI_RING
        _state.update { cur ->
            val relics = if (allRelics) DeskRelic.entries.toSet() else setOf(DeskRelic.STAR_CRYSTAL_JAR)
            cur.copy(
                mode = mode,
                explorationMode = ExplorationMode.IN_COCKPIT,
                launchProgress = if (mode == CabinMode.SPACE_CRUISE) 1f else 0f,
                throttle = if (mode == CabinMode.SPACE_CRUISE) 0.58f else 0f,
                speedKms = if (mode == CabinMode.SPACE_CRUISE) 174f else 0f,
                sector = sector,
                station = matchedStation,
                radioFreqMhz = matchedStation.freqMhz,
                signalStrength = 1.0f,
                lockedStation = matchedStation,
                collectedRelics = relics,
                homePlacedRelics = relics,
                lanternLit = true,
                edisonLit = true,
            )
        }
    }

    fun resetForTest() {
        FlightChart.close();FlightChart.poll()
        _state.value = CabinState()
    }
}
