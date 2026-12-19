package com.starcabin.spatial.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.starcabin.spatial.content.TidePanel
import com.starcabin.spatial.model.CabinState
import com.starcabin.spatial.model.ChartStage
import com.starcabin.spatial.model.FlightChart
import com.starcabin.spatial.model.ChartPlan
import com.starcabin.spatial.model.Drive
import com.starcabin.spatial.model.SystemMap
import com.starcabin.spatial.model.SpacePoint
import com.starcabin.spatial.model.canPlot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.starcabin.spatial.audio.CabinSoundEngine
import com.starcabin.spatial.model.Cargo
import com.starcabin.spatial.StarCabinActionBridge
import com.starcabin.spatial.model.CabinMode
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.ExplorationMode
import com.starcabin.spatial.model.RadioStation
import com.starcabin.spatial.model.SectorId
import com.starcabin.spatial.model.ShipRoomLayout
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.model.SurfaceKind

private val GlassBgTop = Color(0xDF242638)
private val GlassBgBottom = Color(0xEB101822)
private val GlassBorder = Color(0x60EBDAC4)
private val CardBg = Color(0x61344052)
private val CardActiveBg = Color(0xA23C506A)
private val WarnBg = Color(0xD9521C18)
private val WarmGold = Color(0xFFF2CE98)
private val SoftCyan = Color(0xFFA1D9E6)
private val MintGreen = Color(0xFFB1E1CE)
private val AlertCoral = Color(0xFFFF725E)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFFC8DAEE)

/**
 * Window 1 (Left Ultra-Close Retina PICO OS 6 Spatial Tablet — 760x860dp, large crisp 18–26sp typography!):
 * - Real-time Room-Adaptive Starship Floorplan Radar (`SpatialRoomAdaptiveShipKit`: Compact / Standard / Grand Hall!)
 * - 4 Living Open-Galaxy Destinations (Saturn, Skydome VII Hangar, Europa-IX Ice Canyon, Black Hole Dyson Ruin)
 * - Context-Aware Hero Action (Airlock Disembark / Arc-Teleport / Wrist Sonar / Gravity Extractor / Dyson Resonance)
 * - Real-Home MR Museum Launch/Return & Native 3-Window Ecosystem Control.
 */
@Composable
fun StarMapWindowContent(
    isDetachedOsWindow: Boolean = false,
    onToggleLaunch: () -> Unit = { StarCabinStore.toggleLaunch() },
    onSelectSector: (SectorId) -> Unit = { StarCabinStore.selectSector(it) },
    onToggleAirlock: () -> Unit = { StarCabinActionBridge.onRequestAirlockToggle?.invoke() },
    onTeleportNext: () -> Unit = {},
    onTriggerSonar: () -> Unit = { StarCabinStore.triggerEuropaSonar() },
    onTriggerExtract: () -> Unit = { StarCabinActionBridge.onRequestEuropaExtract?.invoke() },
    onDysonResonance: () -> Unit = {},
    onCycleRoomLayout: () -> Unit = {},
    onRecenter: () -> Unit = {},
    onRescanDesk: () -> Unit = {},
    onSteerNudge: (Float, Float) -> Unit = { dx, dy -> StarCabinStore.nudgeSteer(dx, dy) },
    onToggleDetachedWindows: () -> Unit = {},
    onToggleExteriorView: () -> Unit = { StarCabinStore.toggleExteriorView() },
) {
    val state by StarCabinStore.state.collectAsState()
    val isSpace = state.mode == CabinMode.SPACE_CRUISE
    var details by remember(state.mode,state.explorationMode,state.sector) {mutableStateOf(false)}
    val compact=!isDetachedOsWindow && state.explorationMode!=ExplorationMode.ON_FOOT_EUROPA && state.explorationMode!=ExplorationMode.ON_FOOT_HANGAR
    val chartRequest by TidePanel.openChart.collectAsState()
    var seenChart by remember { mutableStateOf(chartRequest) }
    androidx.compose.runtime.LaunchedEffect(chartRequest) {
        if(chartRequest!=seenChart && state.canPlot())FlightChart.show(state)
        seenChart=chartRequest
    }
    val plan by FlightChart.plan.collectAsState()
    val currentPlan=plan
    if (state.warpActive) {
        DeckCard("星际航图    /    航行中","穿越星域") {
            Text(state.fix.goal.chartName+"  "+state.fix.cue(),color=SoftCyan,fontSize=25.sp)
            Text("实际速度  "+SystemMap.distance(state.fix.speed)+"/s",color=TextSecondary,fontSize=20.sp)
            DeckKey("退出跃迁，改用常规巡航","中断跃迁",Modifier.fillMaxWidth(),true){FlightChart.order(Drive.NORMAL)}
            DeckKey("制动","原地制动",Modifier.fillMaxWidth()){FlightChart.order(Drive.BRAKE)}
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(CardBg)){
                Box(Modifier.fillMaxWidth(state.warpProgress.coerceIn(0f,1f)).height(7.dp).background(WarmGold))
            }
        }
        return
    }
    if(currentPlan!=null && state.canPlot() && currentPlan.source==state.sector){
        RouteWindow(state,currentPlan,{FlightChart.take(StarCabinStore.state.value)?.let(onSelectSector)}) {
            FlightChart.close();details=true
        }
        return
    }
    val landing=state.fix.landing
    if(isSpace && landing!=null) {
        val ice=landing.site==SectorId.EUROPA_CANYON
        val ruin=landing.site==SectorId.BLACKHOLE_RUIN
        val foot=state.explorationMode==ExplorationMode.ON_FOOT_COURT || state.explorationMode==ExplorationMode.ON_FOOT_HANGAR || state.explorationMode==ExplorationMode.ON_FOOT_EUROPA
        val p=landing.position
        val dist=if(ice)kotlin.math.hypot(p.x,p.z) else kotlin.math.abs(p.z)
        val h=landing.clearance
        val label=when{
            foot->if(ruin)"自由探索" else if(ice)"冰月徒步" else "机库甲板"
            landing.parked->if(ice)"已着陆" else "已停靠"
            !landing.ready->"调整进场姿态"
            ice->"距地 "+(if(h<1)"${(h*100+.5).toInt()} cm" else SystemMap.distance(h))
            landing.latch>0->"压紧中  ${(landing.latch*100).toInt()}%"
            p.z>15.5->"距库门 "+SystemMap.distance(p.z-15.5)
            else->"距甲板 "+String.format("%.2f m",h)
        }
        DeckCard(if(ruin)"戴森遗迹    /    蝶梦庭" else if(ice)"欧罗巴    /    逆雪原" else "天穹 VII    /    07 号泊位",label){
            if(ruin&&foot){
                Text("左手捏住空处，向后拉行走，松开停步",fontSize=20.sp,color=SoftCyan)
                Text("伸出食指，等它停下。捏住，随手画。",fontSize=20.sp,color=TextSecondary)
                DeckKey("舱门登船","从蝶梦庭登船",Modifier.fillMaxWidth(),false,onToggleAirlock)
            }else if(foot){
                Text(state.onFootWaypointLabel+" · 左手捏合后拉步行",fontSize=22.sp,color=SoftCyan)
                val outside=ice && (dist>45.0||p.y< -1000)
                val walk=if(outside||state.onFootWaypointIndex==1)"走回舷梯" else if(ice)"走向冰芯" else "走向交易台"
                DeckKey(walk,walk,Modifier.fillMaxWidth(),true,onTeleportNext)
                if(outside) Text("握紧左手向后拉可攀坡，转身可看见停留的飞船",fontSize=19.sp,color=TextSecondary)
                if(ice) Text("伸出右手接雪，捏住再抛出去",fontSize=19.sp,color=TextSecondary)
                if(ice&&!outside){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        DeckKey("声呐","声呐",Modifier.weight(1f),false,onTriggerSonar)
                        DeckKey("采集","采集附近冰芯",Modifier.weight(1f),false,onTriggerExtract)
                    }
                }else if(!ice) Text("靠近柜台，触碰台上的星图",fontSize=21.sp,color=TextSecondary)
                DeckKey("舱门登船","从舱门登船",Modifier.fillMaxWidth(),false,onToggleAirlock)
            }else if(landing.ready) {
                val jet=FlightChart.readJets()
                fun move(v:SpacePoint){
                    StarCabinStore.setThrottle(0f)
                    StarCabinStore.setSteer(0f,0f)
                    FlightChart.setJets(if(v==FlightChart.readJets())SpacePoint() else v)
                }
                val raise=SpacePoint(y=1.0)
                if(landing.parked){
                    if(state.dockNotice.isNotBlank())Text(state.dockNotice,fontSize=22.sp,color=WarmGold)
                    else if(!ice)Text(String.format("已锁定   ·   接地速度 %.2f m/s",landing.contactSpeed),fontSize=22.sp,color=SoftCyan)
                    DeckKey("下船探索","从舷侧下船",Modifier.fillMaxWidth(),true,onToggleAirlock)
                    DeckKey("起飞","垂直起飞",Modifier.fillMaxWidth()){move(raise)}
                    if(!ice&&!ruin)DeckKey(if(state.dockRequested)"回驾驶舱" else "立体靠港","切换空间站立体窗口",Modifier.fillMaxWidth()){
                        StarCabinStore.requestDockTable(!state.dockRequested)
                    }
                }else{
                    val cue=when{
                        landing.latch>0->"已接地 · 等待锁定"
                        landing.issue.isNotEmpty()->landing.issue
                        landing.aiming->"右手对准窗外地表，再捏合"
                        landing.remaining>0->"距航点 "+SystemMap.distance(landing.remaining)+" · 平移接管"
                        landing.arc>0->"绕飞剩余 ${Math.toDegrees(landing.arc).toInt()}° · 随时接管"
                        ice&&h>120->"沿月面自由飞行 · 下降查看坡度"
                        !ice&&landing.pad->"点靠泊 · 辅助对正并缓降"
                        landing.pad->"可以降落 · 下降至触地"
                        ice->"横移找平地"
                        p.z>=22.6&&p.y !in 2.32..7.4->"前进 · 匹配库门高度"
                        p.z>15.5->"前进穿过库门 · 后退出港"
                        p.z>5.5->"前进至泊位上方"
                        else->if(p.x>0)"向左移至泊位" else "向右移至泊位"
                    }
                    Text(cue,fontSize=23.sp,color=SoftCyan)
                    if(ice)Text(String.format("坡度 %.1f°   ·   垂速 %+.2f m/s",landing.grade,-landing.downward),fontSize=20.sp,color=TextSecondary)
                    else {
                        fun axis(v:Double,negative:String,positive:String)=if(kotlin.math.abs(v)<.05)"对正"
                            else (if(v<0)negative else positive)+String.format(" %.2f m",kotlin.math.abs(v))
                        Text(axis(p.x,"右移","左移")+"    ·    "+axis(p.z,"后退","前进")+
                            String.format("\n平移 %.2f    ·    垂速 %+.2f m/s",kotlin.math.hypot(landing.relative.x,landing.relative.z),-landing.downward),
                            fontSize=21.sp,color=TextSecondary)
                    }
                    val axes=listOf("左移" to SpacePoint(-1.0),"前进" to SpacePoint(z=1.0),"右移" to SpacePoint(1.0),
                        "升高" to raise,"后退" to SpacePoint(z=-1.0),(if(ice||!landing.pad)"下降" else "靠泊") to SpacePoint(y=-1.0))
                    for(group in axes.chunked(3)){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            for((name,v) in group)DeckKey(name,name,Modifier.weight(1f),jet==v){move(v)}
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        if(ice&&landing.altitude>=30000) DeckKey(if(landing.arc>0)"中断绕飞" else "绕飞半周","沿月面绕飞",Modifier.weight(1f)){
                            FlightChart.setJets();StarCabinStore.setThrottle(0f);StarCabinStore.setSteer(0f,0f);FlightChart.order(Drive.ORBIT)
                        }
                        DeckKey("悬停","关闭推进器",Modifier.weight(1f)){FlightChart.setJets();StarCabinStore.setThrottle(0f);FlightChart.order(Drive.BRAKE)}
                        if(!ice&&!ruin)DeckKey(if(state.dockRequested)"回驾驶舱" else "立体靠港","切换空间站立体窗口",Modifier.weight(1.45f),!state.dockRequested) {
                            StarCabinStore.requestDockTable(!state.dockRequested)
                        }
                        if(state.canPlot()&&!state.dockRequested) DeckKey("星图","查看航线",Modifier.weight(1f)){FlightChart.setJets();FlightChart.show(state)}
                    }
                    if(ice&&h>=2)DeckKey(if(landing.aiming)"取消选点" else "右手选地表航点","指向可见地表再捏合",Modifier.fillMaxWidth()){
                        FlightChart.setJets();StarCabinStore.setThrottle(0f);StarCabinStore.setSteer(0f,0f);FlightChart.order(Drive.SURFACE_PICK)
                    } else Text("点按持续推进，再按一次停止",fontSize=19.sp,color=TextSecondary)
                }
            }
        }
        return
    }
    if (compact && !details) {
        Navigation(state,{if(state.canPlot()) FlightChart.show(state) else details=true},onToggleLaunch,onToggleAirlock,onTeleportNext,onToggleDetachedWindows,onToggleExteriorView,onDysonResonance)
        return
    }
    val onFootHangar = state.explorationMode == ExplorationMode.ON_FOOT_HANGAR
    val onFootEuropa = state.explorationMode == ExplorationMode.ON_FOOT_EUROPA
    val wreck = state.explorationMode == ExplorationMode.WRECK
    val isOnFoot = onFootHangar || onFootEuropa || wreck
    val inBlackHole = isSpace && !isOnFoot && state.fix.near == SectorId.BLACKHOLE_RUIN
    val shape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassBgTop, GlassBgBottom)))
            .border(2.2.dp, if (state.asteroidWarning) AlertCoral else GlassBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        // 1. High-Contrast Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.asteroidWarning -> AlertCoral
                                isOnFoot -> MintGreen
                                isSpace -> SoftCyan
                                else -> WarmGold
                            },
                        ),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (isOnFoot) state.explorationMode.titleZh else "航行仪表 · ${state.sector.titleZh}",
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                if(compact) BigActionChip("收起","收起仪表",accent=WarmGold){details=false}
                val mix by CabinSoundEngine.mix.collectAsState()
                Text(text=when {
                    state.warpActive -> "跃迁"
                    isOnFoot -> "探索"
                    isSpace -> SystemMap.distance(state.fix.speed)+"/s"
                    else -> "MR"
                },color=SoftCyan,fontSize=18.sp)
                BigActionChip(if(mix.muted) "恢复声音" else "静音","切换全局静音",accent=if(mix.muted) WarmGold else SoftCyan) {
                    CabinSoundEngine.change { it.copy(muted=!it.muted) }
                }
            }
        }

        val field = state.fix.near == SectorId.SATURN_RINGS
        if (!isSpace || field || state.transmitting) {
            val clue = when {
                !state.sceneReady -> "正在装配星舱…"
                state.transmitting -> "光流重组中 · 保持坐姿"
                state.hauling -> "锁扣已松开 · 正在收回"
                state.charge > 0 -> if (state.charge == 100) "松手传送" else "正在蓄能  ${state.charge}%"
                state.cargo == Cargo.IN_HOLD -> if (wreck) "锁扣就绪 · 就地打开" else if (isSpace) "桌面留有一只货箱" else "货箱已送达 · 轻点开箱"
                state.cargo == Cargo.OPEN -> "已收藏 · ${StarCabinStore.nextRelic(state.salvageTrips-1).shortZh}   +2 晶石"
                wreck -> if (state.onFootWaypointIndex == 1) "货架 07 · 捏住前扣上提" else "左手捏住，向后拉动漂行"
                !isSpace -> "把手伸向桌面，也可点按机械臂打捞"
                else -> "轻点星尘传送，坐着就能出舱"
            }
            Text(text = clue, color = WarmGold, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (!isSpace) {
                BigActionChip("舱型 · ${state.roomLayout.titleZh}", "切换房间自适应飞船布局",
                    Modifier.fillMaxWidth(), SoftCyan, onCycleRoomLayout)
            }
        } else {
        // 2. Room-Adaptive Starship Floorplan Live Scanner Card (NEW KILLER PICO SPATIAL FEATURE!)
        val adaptShape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(106.dp)
                .clip(adaptShape)
                .background(if (state.asteroidWarning) WarnBg else Color(0xD80A1626))
                .border(1.5.dp, if (state.asteroidWarning) AlertCoral else MintGreen.copy(alpha = 0.72f), adaptShape)
                .semantics { contentDescription = "切换房间自适应飞船布局" }
                .clickable { onCycleRoomLayout() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live Room Footprint + Starship Hull Scale Mini-Blueprint Canvas!
            Canvas(modifier = Modifier.size(86.dp)) {
                val pad = 6f
                val rw = size.width - pad * 2
                val rh = size.height - pad * 2
                // Outer real room play-zone boundary
                val roomFracW = (state.roomLayout.playW / 4.0f).coerceIn(0.42f, 1.0f)
                val roomFracD = (state.roomLayout.playD / 3.4f).coerceIn(0.42f, 1.0f)
                val boxW = rw * roomFracW
                val boxH = rh * roomFracD
                val bx = (size.width - boxW) * 0.5f
                val by = (size.height - boxH) * 0.5f
                drawRect(
                    color = MintGreen.copy(alpha = 0.22f),
                    topLeft = Offset(bx, by),
                    size = Size(boxW, boxH),
                )
                drawRect(
                    color = MintGreen,
                    topLeft = Offset(bx, by),
                    size = Size(boxW, boxH),
                    style = Stroke(width = 2.6f),
                )
                // Adapted starship hull silhouette inside the real room footprint!
                val shipW = boxW * (0.46f * state.roomLayout.shipScaleX).coerceIn(0.32f, 0.72f)
                val shipH = boxH * (0.64f * state.roomLayout.shipScaleZ).coerceIn(0.42f, 0.80f)
                drawOval(
                    color = SoftCyan.copy(alpha = 0.35f),
                    topLeft = Offset((size.width - shipW) * 0.5f, (size.height - shipH) * 0.5f),
                    size = Size(shipW, shipH),
                )
                drawOval(
                    color = WarmGold,
                    topLeft = Offset((size.width - shipW) * 0.5f, (size.height - shipH) * 0.5f),
                    size = Size(shipW, shipH),
                    style = Stroke(width = 2.4f),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "房间自适应 · ${state.roomLayout.titleZh}",
                        color = MintGreen,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                    Text(
                        text = "点此切舱型 ▶",
                        color = WarmGold,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = state.fitNote+" · "+state.roomDimensionsLabel,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "护盾 ${state.shieldPct}% · 晶石 ${state.crystalCount} · 展品 ${state.collectedRelics.size}/${DeskRelic.entries.size} · 网格 ${state.roomMeshCount}",
                    color = TextSecondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
            }
        }

        }
        if(state.canPlot()){
            DeckKey("展开星际航图","从星象仪选择航线",Modifier.fillMaxWidth()) { FlightChart.show(state) }
        }
        // 4. Context-Aware Primary Gameplay Action Bar (Airlock / Arc-Teleport / Sonar / Extract / Dyson Resonance!)
        if (wreck) {
            when {
                state.cargo == Cargo.OPEN -> {
                    Text("发现  ${StarCabinStore.nextRelic(state.salvageTrips-1).shortZh}",color=WarmGold,fontSize=27.sp)
                    Text("已同步到家中展柜    +2 晶石",color=MintGreen,fontSize=21.sp)
                }
                state.onFootWaypointIndex == 0 -> {
                    Text("货架 07  ·  发现密封箱",color=TextPrimary,fontSize=25.sp)
                    BigActionChip("辅助飞往货架", "前往货架", Modifier.fillMaxWidth(), SoftCyan, onTeleportNext)
                }
                else -> {
                    Text("捏住箱扣向上提，或点按开箱",color=TextPrimary,fontSize=22.sp)
                    BigActionChip("打开橙箱", "现场开箱", Modifier.fillMaxWidth(), WarmGold) {
                        StarCabinActionBridge.onSalvage?.invoke()
                    }
                }
            }
            BigActionChip("星尘传送 · 返回驾驶座", "星尘返航", Modifier.fillMaxWidth(), MintGreen, onToggleAirlock)
        } else if (!isSpace) {
            val action = when (state.cargo) {
                Cargo.FREE -> if (state.hauling) "正在收回…" else "机械臂打捞"
                Cargo.IN_HOLD -> "打开货箱"
                Cargo.OPEN -> "陈列藏品 · 下一趟"
            }
            BigActionChip(action,action,Modifier.fillMaxWidth(),WarmGold) { StarCabinActionBridge.onSalvage?.invoke() }
        } else if (isOnFoot) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                BigActionChip(
                    label = "步行前往",
                    semanticsLabel = "步行到下一处",
                    accent = SoftCyan,
                    modifier = Modifier.weight(1f),
                    onClick = onTeleportNext,
                )
                if (onFootEuropa) {
                    BigActionChip(
                        label = "腕表声呐",
                        semanticsLabel = "腕表声呐扫描",
                        accent = MintGreen,
                        modifier = Modifier.weight(1f),
                        onClick = onTriggerSonar,
                    )
                    BigActionChip(
                        label = "重力采掘",
                        semanticsLabel = "采掘极光晶簇",
                        accent = WarmGold,
                        modifier = Modifier.weight(1f),
                        onClick = onTriggerExtract,
                    )
                } else {
                    BigActionChip(
                        label = "返回驾驶座",
                        semanticsLabel = "返回飞船驾驶座",
                        accent = WarmGold,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAirlock,
                    )
                }
            }
            if (onFootEuropa) {
                BigActionChip(
                    label = "星尘传送 · 返回驾驶座",
                    semanticsLabel = "返回飞船驾驶座",
                    accent = WarmGold,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onToggleAirlock,
                )
            }
        } else {
            val airlockShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(airlockShape)
                    .background(Color(0xDD11463D))
                    .border(2.2.dp, MintGreen, airlockShape)
                    .semantics {
                        contentDescription = "星尘传送出舱"
                        onClick { onToggleAirlock(); true }
                    }
                    .pointerInput(state.sector) {
                        detectTapGestures(onPress = {
                            coroutineScope {
                                val meter = launch {
                                    repeat(10) { delay(55); StarCabinStore.charge((it+1)*10) }
                                }
                                try {
                                    if (tryAwaitRelease()) onToggleAirlock()
                                } finally {
                                    meter.cancel()
                                    StarCabinStore.charge(0)
                                }
                            }
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when (state.fix.near) {
                        SectorId.SKYDOME_HANGAR -> "星尘传送 · 天穹机库"
                        SectorId.EUROPA_CANYON -> "星尘传送 · 欧罗巴冰谷"
                        else -> "星尘出舱 · 自由漂行"
                    },
                    color = MintGreen,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }

        if (wreck) {
            if (isDetachedOsWindow) BigActionChip("收起多窗","收起独立多窗", Modifier.fillMaxWidth(), SoftCyan,onToggleDetachedWindows)
            return@Column
        }
        // 5. Primary Real-Home MR Museum <-> Space Launch Button
        val launchShape = RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(launchShape)
                .background(if (isSpace) Color(0xDD1A3752) else Color(0xF0C97E22))
                .border(2.2.dp, if (isSpace) SoftCyan else WarmGold, launchShape)
                .semantics { contentDescription = if (isSpace) "回到真实家园MR博物馆" else "拉起推杆升空入轨" }
                .clickable { onToggleLaunch() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isSpace) "返回真实书桌" else "升空入轨 · 驾驶舱",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        // 6. Clean Utility Bar (Exterior / Recenter / Scan Room / Native Tri-Window)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BigActionChip(
                label = if (!isSpace) "立体展窗" else if (state.exteriorView) "回驾驶座" else "外部飞船",
                semanticsLabel = if (!isSpace) "查看最新藏品" else "切换外部飞船视角",
                accent = WarmGold,
                modifier = Modifier.weight(1f),
                onClick = { if (!isSpace) StarCabinActionBridge.onInspectVolume?.invoke() else onToggleExteriorView() },
            )
            BigActionChip(
                label = "对齐眼前",
                semanticsLabel = "对齐眼前",
                accent = MintGreen,
                modifier = Modifier.weight(0.95f),
                onClick = onRecenter,
            )
            BigActionChip(
                label = if (isDetachedOsWindow || state.detachedWindowsOpen) "收起多窗" else "展开多窗",
                semanticsLabel = if (isDetachedOsWindow || state.detachedWindowsOpen) "收起独立多窗" else "拆出系统多窗",
                accent = SoftCyan,
                modifier = Modifier.weight(1.05f),
                onClick = onToggleDetachedWindows,
            )
        }

        // 7. Quick Steer / Rescan Strip
        if (!isSpace) {
            BigActionChip("重新扫描桌面","扫描真桌与房间",Modifier.fillMaxWidth(),SoftCyan,onRescanDesk)
        } else Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BigActionChip(
                label = "◀ 左偏航",
                semanticsLabel = "左避让陨石",
                accent = SoftCyan,
                modifier = Modifier.weight(1f),
                onClick = { onSteerNudge(-0.55f, 0f) },
            )
            BigActionChip(
                label = "右偏航 ▶",
                semanticsLabel = "右避让陨石",
                accent = SoftCyan,
                modifier = Modifier.weight(1f),
                onClick = { onSteerNudge(0.55f, 0f) },
            )
            BigActionChip(
                label = "扫真屋",
                semanticsLabel = "扫描真桌与房间",
                accent = MintGreen,
                modifier = Modifier.weight(0.9f),
                onClick = onRescanDesk,
            )
        }
    }
}

/**
 * Window 2 (3rd Native PICO OS 6 WindowContainer — `TROPHY_WINDOW_ID`):
 * Whole-Room MR Interstellar Trophy Museum & Skydome VII Space Station Exchange Counter!
 */
@Composable
fun TrophyVaultWindowContent(
    onTradeOrPlaceTrophy: (DeskRelic) -> Unit = { StarCabinStore.tradeOrClaimTrophy(it) },
    onToggleLaunch: () -> Unit = { StarCabinStore.toggleLaunch() },
    onCloseDetachedWindows: () -> Unit = {},
) {
    val state by StarCabinStore.state.collectAsState()
    val inHangar = state.explorationMode == ExplorationMode.ON_FOOT_HANGAR || state.sector == SectorId.SKYDOME_HANGAR
    val shape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassBgTop, GlassBgBottom)))
            .border(2.2.dp, WarmGold.copy(alpha = 0.85f), shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (inHangar) "天穹空间站 · 战利品交易所" else "全屋MR星际博物馆",
                    color = WarmGold,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "${state.realHomeSurfaceSummary} · 晶石 ${state.crystalCount}",
                    color = MintGreen,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            BigActionChip(
                label = "收起多窗",
                semanticsLabel = "收起独立多窗",
                accent = SoftCyan,
                onClick = onCloseDetachedWindows,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DeskRelic.entries.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    rowItems.forEach { relic ->
                        val owned = relic in state.collectedRelics
                        val placed = relic in state.homePlacedRelics
                        val cardShape = RoundedCornerShape(16.dp)
                        val surfaceColor = when (relic.surfaceKind) {
                            SurfaceKind.TABLE -> SoftCyan
                            SurfaceKind.FLOOR -> MintGreen
                            SurfaceKind.WALL -> WarmGold
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(92.dp)
                                .clip(cardShape)
                                .background(if (placed) CardActiveBg else CardBg)
                                .border(
                                    width = if (placed) 2.dp else 1.2.dp,
                                    color = if (owned) surfaceColor else Color(0x55758BA6),
                                    shape = cardShape,
                                )
                                .semantics { contentDescription = "陈列战利品_${relic.shortZh}" }
                                .clickable { onTradeOrPlaceTrophy(relic) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "[${relic.surfaceKind.titleZh}]",
                                    color = surfaceColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = when {
                                        placed -> "★ 已摆真屋"
                                        owned -> "点此摆放"
                                        relic.tradeCost > 0 -> "兑换(${relic.tradeCost}晶)"
                                        else -> relic.sourceZh
                                    },
                                    color = if (placed) WarmGold else TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = relic.shortZh,
                                color = TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                            Text(
                                text = relic.sourceZh,
                                color = TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        val homeShape = RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(homeShape)
                .background(Color(0xDD174056))
                .border(2.dp, SoftCyan, homeShape)
                .semantics { contentDescription = "切换家园MR陈列查看" }
                .clickable { onToggleLaunch() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (state.mode == CabinMode.MR_DESK) "已在真实家园 · 点卡片自由摆桌/地/墙" else "立刻回家 · 查看全屋桌/地/墙展品",
                color = SoftCyan,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

/**
 * Window 3 (Right Ultra-Close Retina PICO OS 6 Spatial Tablet — 760x860dp):
 * Crisp Analog FM Radio + 25:00 Focus Camp + Direct 4-Trophy Claim/Place Cards + Tractor Beam!
 */
@Composable
fun RadioLogWindowContent(
    isDetachedOsWindow: Boolean = false,
    onNudgeFreq: (Float) -> Unit = { StarCabinStore.nudgeFrequency(it) },
    onCycleStation: (Int) -> Unit = { StarCabinStore.cycleStation(it) },
    onTriggerTractor: () -> Unit = { StarCabinStore.onCrystalCaptured() },
    onTradeOrPlaceTrophy: (DeskRelic) -> Unit = { StarCabinStore.tradeOrClaimTrophy(it) },
    onToggleFocus: () -> Unit = { StarCabinStore.toggleFocusTimer() },
    onToggleLantern: () -> Unit = { StarCabinStore.toggleLantern() },
    onCloseDetachedWindows: () -> Unit = {},
) {
    val state by StarCabinStore.state.collectAsState()
    var details by remember(state.mode,state.explorationMode,state.sector){ mutableStateOf(false) }
    val compact=!isDetachedOsWindow && state.explorationMode==ExplorationMode.IN_COCKPIT && !state.exteriorView
    if(compact && !details) {
        FieldBook(state){details=true}
        return
    }
    val mins = state.focusSecondsLeft / 60
    val secs = state.focusSecondsLeft % 60
    val timeText = "%02d:%02d".format(mins, secs)
    val shape = RoundedCornerShape(28.dp)
    val signalLocked = state.lockedStation != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassBgTop, GlassBgBottom)))
            .border(2.2.dp, GlassBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "太空电台 · 战利品陈列",
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if(compact) {
                    BigActionChip("物件归位","物件归位",accent=SoftCyan){TidePanel.action?.invoke("ResetDesk")}
                    BigActionChip("收起","收起电台",accent=WarmGold){details=false}
                }
                if (isDetachedOsWindow) {
                    BigActionChip(
                        label = "收起多窗",
                        semanticsLabel = "收起独立多窗",
                        accent = SoftCyan,
                        onClick = onCloseDetachedWindows,
                    )
                }
                BigActionChip(
                    label = if (state.lanternLit) "暖灯 开" else "暖灯 暗",
                    semanticsLabel = "开关黄铜暖灯",
                    accent = WarmGold,
                    onClick = onToggleLantern,
                )
            }
        }

        val mix by CabinSoundEngine.mix.collectAsState()
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            BigActionChip("音乐 " + if(mix.music) "开" else "关","切换音乐",Modifier.weight(1f),
                if(mix.music && !mix.muted) MintGreen else TextSecondary) {
                CabinSoundEngine.change { it.copy(music=!it.music) }
            }
            BigActionChip("环境 " + if(mix.ambience) "开" else "关","切换环境音",Modifier.weight(1f),
                if(mix.ambience && !mix.muted) MintGreen else TextSecondary) {
                CabinSoundEngine.change { it.copy(ambience=!it.ambience) }
            }
            BigActionChip("音效 " + if(mix.effects) "开" else "关","切换音效",Modifier.weight(1f),
                if(mix.effects && !mix.muted) MintGreen else TextSecondary) {
                CabinSoundEngine.change { it.copy(effects=!it.effects) }
            }
        }

        // Crisp Big FM Radio + Focus Timer Split
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val cardShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .weight(1.42f)
                    .height(190.dp)
                    .clip(cardShape)
                    .background(CardBg)
                    .border(1.5.dp, if (signalLocked) WarmGold.copy(alpha = 0.75f) else Color(0x557A97B5), cardShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "FM %.1f".format(state.radioFreqMhz),
                        color = if (signalLocked) WarmGold else TextSecondary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = if (signalLocked) "信号锁定" else "白噪搜频",
                        color = if (signalLocked) MintGreen else AlertCoral,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Text(
                    text = state.lockedStation?.titleZh ?: "88.4 / 94.2 / 101.6 / 106.8",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp),
                ) {
                    val yMid = size.height * 0.55f
                    drawLine(
                        color = Color(0x6685A9C8),
                        start = Offset(8f, yMid),
                        end = Offset(size.width - 8f, yMid),
                        strokeWidth = 4f,
                        cap = StrokeCap.Round,
                    )
                    RadioStation.entries.forEach { st ->
                        val frac = ((st.freqMhz - 88.0f) / 20.0f).coerceIn(0f, 1f)
                        val sx = 8f + frac * (size.width - 16f)
                        val isHit = state.lockedStation == st
                        drawCircle(
                            color = if (isHit) MintGreen else SoftCyan,
                            radius = if (isHit) 7f else 4.5f,
                            center = Offset(sx, yMid),
                        )
                    }
                    val needleFrac = ((state.radioFreqMhz - 88.0f) / 20.0f).coerceIn(0f, 1f)
                    val nx = 8f + needleFrac * (size.width - 16f)
                    drawLine(
                        color = AlertCoral,
                        start = Offset(nx, 2f),
                        end = Offset(nx, size.height - 2f),
                        strokeWidth = 4.5f,
                        cap = StrokeCap.Round,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    BigActionChip(
                        label = "-0.4",
                        semanticsLabel = "微调降频",
                        modifier = Modifier.weight(0.75f),
                        onClick = { onNudgeFreq(-0.4f) },
                    )
                    BigActionChip(
                        label = "+0.4",
                        semanticsLabel = "微调升频",
                        modifier = Modifier.weight(0.75f),
                        onClick = { onNudgeFreq(0.4f) },
                    )
                    BigActionChip(
                        label = "下个电台 ▶",
                        semanticsLabel = "切换下一电台",
                        accent = WarmGold,
                        modifier = Modifier.weight(1.45f),
                        onClick = { onCycleStation(1) },
                    )
                }
            }

            // 25:00 Focus Pomodoro Ring
            Box(
                modifier = Modifier
                    .weight(0.86f)
                    .height(190.dp)
                    .clip(cardShape)
                    .background(CardBg)
                    .border(1.5.dp, SoftCyan.copy(alpha = 0.65f), cardShape)
                    .semantics { contentDescription = "开关专注露营计时" }
                    .clickable { onToggleFocus() }
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val frac = (state.focusSecondsLeft / (25f * 60f)).coerceIn(0f, 1f)
                Canvas(modifier = Modifier.size(126.dp)) {
                    drawArc(
                        color = Color(0x4466E8FF),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 9f, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = if (state.focusRunning) MintGreen else SoftCyan,
                        startAngle = -90f,
                        sweepAngle = 360f * frac,
                        useCenter = false,
                        style = Stroke(width = 9f, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = timeText, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = if (state.focusRunning) "专注中" else "专注露营",
                        color = if (state.focusRunning) MintGreen else TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (!isDetachedOsWindow && state.mode == CabinMode.MR_DESK) {
            val cargoLabel = when {
                state.hauling -> "正在收回"
                state.cargo == Cargo.FREE -> "机械臂待命"
                state.cargo == Cargo.IN_HOLD -> "货箱已送达"
                else -> StarCabinStore.nextRelic(state.salvageTrips-1).shortZh
            }
            Text(text = "回收舱   /   " + cargoLabel, color = WarmGold, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(text = "已开箱  ${state.salvageTrips}      晶石  ${state.crystalCount}", color = TextPrimary, fontSize = 22.sp)
            BigActionChip("收藏与电台 · 展开独立窗口","展开收藏与电台",Modifier.fillMaxWidth(),MintGreen) {
                StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke()
            }
            val exhibit = if (state.salvageTrips == 0 || state.cargo == Cargo.IN_HOLD)
                "土星" else StarCabinStore.nextRelic(state.salvageTrips-1).shortZh
            BigActionChip("立体展窗 · $exhibit","打开立体展窗",Modifier.fillMaxWidth(),WarmGold) {
                StarCabinActionBridge.onInspectVolume?.invoke()
            }
            Text(text = if (state.cargo == Cargo.OPEN) "收起后可在家中查看藏品" else "遥控回收，或升空传送到废船内部",
                color = TextSecondary,fontSize = 19.sp)
            return@Column
        }
        // Featured 4 Multi-Surface Home MR Trophies (Desk / Floor / Wall — big razor-sharp cards!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "全屋星际战利品 (${state.collectedRelics.size}/${DeskRelic.entries.size})",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = "晶石 ${state.crystalCount} 颗",
                color = WarmGold,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        val featuredTrophies = listOf(
            DeskRelic.STATION_HOLO,
            DeskRelic.AURORA_CLUSTER,
            DeskRelic.VOYAGER_PROBE,
            DeskRelic.STARCHART_PLAQUE,
        )
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            featuredTrophies.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { relic ->
                        val owned = relic in state.collectedRelics
                        val placed = relic in state.homePlacedRelics
                        val slotShape = RoundedCornerShape(16.dp)
                        val surfAccent = when (relic.surfaceKind) {
                            SurfaceKind.TABLE -> SoftCyan
                            SurfaceKind.FLOOR -> MintGreen
                            SurfaceKind.WALL -> WarmGold
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(106.dp)
                                .clip(slotShape)
                                .background(if (placed) CardActiveBg else CardBg)
                                .border(
                                    width = if (placed) 2.2.dp else 1.2.dp,
                                    color = if (owned) surfAccent else Color(0x5584A8CA),
                                    shape = slotShape,
                                )
                                .semantics { contentDescription = "陈列战利品_${relic.shortZh}" }
                                .clickable { onTradeOrPlaceTrophy(relic) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "[${relic.surfaceKind.titleZh}]",
                                    color = surfAccent,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = when {
                                        placed -> "★ 已摆真屋"
                                        owned -> "点此摆放"
                                        relic.tradeCost > 0 -> "兑换(${relic.tradeCost}晶)"
                                        else -> relic.sourceZh
                                    },
                                    color = if (placed) WarmGold else TextSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = relic.shortZh,
                                color = TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                            Text(
                                text = relic.sourceZh,
                                color = TextSecondary,
                                fontSize = 14.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Deep-Space Telemetry / Magnetic Core Sample Action Button
        val tractorShape = RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(tractorShape)
                .background(Color(0xDD144058))
                .border(2.2.dp, SoftCyan, tractorShape)
                .semantics { contentDescription = "发射牵引光束捕获星晶" }
                .clickable { onTriggerTractor() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (state.explorationMode == ExplorationMode.ON_FOOT_EUROPA) {
                    "✦ 启动磁力核心采掘器 · 提取地热冰晶"
                } else {
                    "✦ 同步深空遥测阵列 · 解锁星际博物馆藏品"
                },
                color = SoftCyan,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        // Clear Readable Live Narrative / Tip Footer
        Text(
            text = state.inspectedRelic?.storyZh ?: state.bannerText,
            color = TextSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RecenterPillContent(onRecenter: () -> Unit, onCourt:()->Unit={},onFrost:()->Unit={}) {
    val state by StarCabinStore.state.collectAsState()
    if(state.rescueLine==com.starcabin.spatial.model.RescueFlight.CALL_TEXT){
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(12.dp), verticalAlignment=Alignment.CenterVertically){
            DeckKey("首航","继续首航",Modifier.weight(1f),true,onRecenter)
            DeckKey("蝶梦庭","第四幕 · 跃迁至蝶梦庭外",Modifier.weight(1f),false,onCourt)
            DeckKey("逆雪原","跃迁至欧罗巴逆雪原上空",Modifier.weight(1f),false,onFrost)
        }
        return
    }
    val label=if(state.explorationMode==ExplorationMode.ON_FOOT_COURT)"舱门 · 返回驾驶座" else state.rescueLine.ifEmpty{"✦ 点击将星舱重新对齐到眼前"}
    val pillShape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(pillShape)
            .background(Color(0xF00A1424))
            .border(2.dp, WarmGold, pillShape)
            .semantics { contentDescription = label }
            .clickable { onRecenter() }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = WarmGold,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
private fun BigActionChip(
    label: String,
    semanticsLabel: String,
    modifier: Modifier = Modifier,
    accent: Color = SoftCyan,
    onClick: () -> Unit,
) {
    val chipShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(chipShape)
            .background(Color(0x77415064))
            .border(1.dp, accent.copy(alpha = 0.29f), chipShape)
            .semantics { contentDescription = semanticsLabel }
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

// Cockpit windows stay outboard. Full workspaces remain available on the PICO desktop.
@Composable
private fun DeckKey(text:String,description:String,mod:Modifier=Modifier,main:Boolean=false,click:()->Unit) {
    val form=RoundedCornerShape(22.dp)
    Box(mod.height(if(main)84.dp else 69.dp).clip(form)
        .background(if(main) Brush.horizontalGradient(listOf(Color(0xFFF1CA8F),Color(0xFFEDB77E)))
                    else Brush.horizontalGradient(listOf(Color(0x224B6D88),Color(0x268AA6BE))))
        .semantics {contentDescription=description}.clickable(onClick=click).padding(horizontal=18.dp),
        contentAlignment=Alignment.Center) {
        Text(text,color=if(main) Color(0xFF261D19) else TextPrimary,fontSize=if(main) 32.sp else 27.sp,
            fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
private fun DeckCard(eyebrow:String,title:String,content:@Composable ()->Unit) {
    val shape=RoundedCornerShape(44.dp)
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        Column(Modifier.width(598.dp).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xD1282B3B),Color(0xDB10182A),Color(0xDC111B27))))
            .border(1.8.dp,Color(0x5AE9DAC2),shape).padding(horizontal=32.dp,vertical=27.dp),
            verticalArrangement=Arrangement.spacedBy(18.dp)) {
            Text(eyebrow,color=WarmGold,fontWeight=FontWeight.Medium,fontSize=23.sp,maxLines=1)
            Text(title,color=TextPrimary,fontSize=42.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
            content()
        }
    }
}

@Composable
private fun Navigation(st:CabinState,details:()->Unit,launch:()->Unit,transfer:()->Unit,walk:()->Unit,
                       windows:()->Unit,exterior:()->Unit,pulse:()->Unit) {
    val home=st.mode==CabinMode.MR_DESK
    val wreck=st.explorationMode==ExplorationMode.WRECK
    val near=wreck && st.onFootWaypointIndex==1
    val open=st.cargo==Cargo.OPEN
    val tide by TidePanel.hud.collectAsState()
    val title=when {
        wreck && !near->"自由漂行"
        wreck && !open ->"找到货箱了"
        wreck ->StarCabinStore.nextRelic(st.salvageTrips-1).shortZh
        home && st.cargo==Cargo.IN_HOLD->"货箱已到舱"
        home && open->"打捞成功"
        home && st.roomUnmapped -> "环顾四周，再试一次"
        home && st.roomSky -> "银河漫入房间"
        home ->"从书桌出发"
        else->st.fix.near?.titleZh?:"飞往 "+st.fix.goal.chartName
    }
    val eyebrow=when {
        st.gateHint.isNotEmpty() && !wreck && !st.roomSky -> st.gateHint
        home && st.roomSky -> "星光投影    /    生活舱"
        home && st.cargo==Cargo.FREE -> "停泊    /    舱内星光"
        home->"01    /    星舱枕梦       ·       停泊"
        wreck->"03    /    舱外探索      ·      ${if(near)"货架" else "入口"}"
        else->(if(st.fix.guided)"定向巡航" else "手动驾驶")+"   ·   "+SystemMap.distance(st.fix.speed)+"/s"
    }
    DeckCard(eyebrow,title) {
        if(wreck) {
            Text(when { !near->"左手捏住往后拉，松手滑行"; !open->"捏住前扣，向上提起"; tide.hand.isNotEmpty()->tide.instruction;else->"捏起藏品，翻腕查看" },
                color=TextSecondary,fontSize=29.sp)
            if(!near&&st.fix.near==SectorId.SATURN_RINGS) DeckKey("辅助飞往货架","前往货架",Modifier.fillMaxWidth(),true,walk)
            else if(near&&!open) DeckKey("辅助开箱","现场开箱",Modifier.fillMaxWidth()){ StarCabinActionBridge.onSalvage?.invoke() }
            DeckKey("返回驾驶座","星尘返航",Modifier.fillMaxWidth(),open,transfer)
        } else {
            if(home) {
                if(st.cargo!=Cargo.FREE) {
                    val label=if(open) "陈列藏品" else "打开货箱"
                    DeckKey(label,label,Modifier.fillMaxWidth(),true){StarCabinActionBridge.onSalvage?.invoke()}
                }
                if(st.cargo==Cargo.FREE) {
                    DeckKey(if(st.roomSky)"收回星光" else "让银河漫入房间",
                        if(st.roomSky)"收回房间星光" else "展开房间星空",Modifier.fillMaxWidth(),true) {
                        StarCabinStore.toggleRoomSky()
                    }
                }
                if(st.sceneReady) DeckKey("升空入轨","拉起推杆升空入轨",Modifier.fillMaxWidth(),false,launch)
                else Text("正在准备航线…",color=SoftCyan,fontSize=28.sp)
            } else {
                Text(st.fix.goal.chartName+"    "+st.fix.cue(),color=SoftCyan,fontSize=22.sp,maxLines=1)
                when {
                    st.exteriorView -> DeckKey("回驾驶座","返回驾驶座",Modifier.fillMaxWidth(),true,exterior)
                    st.throttle>0f||st.fix.speed>.1||st.fix.guided -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        DeckKey("制动","停止推进",Modifier.weight(1f),true){ FlightChart.order(Drive.BRAKE) }
                        if(st.fix.guided)DeckKey("接管","手动接管",Modifier.weight(1f)){FlightChart.order(Drive.RELEASE)}
                    }
                    st.fix.near?.canDisembark==true -> DeckKey("进近航线","选择停靠或着陆航线",Modifier.fillMaxWidth(),true){FlightChart.show(st)}
                    else -> DeckKey("星尘出舱","星尘传送出舱",Modifier.fillMaxWidth(),true,transfer)
                }
                DeckKey("返回书桌","回到真实家园MR博物馆",Modifier.fillMaxWidth(),click=launch)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                DeckKey(if(home || st.exteriorView)"仪表" else "星图","打开导航面板",Modifier.weight(1f),click=details)
                DeckKey("分开三窗","拆出系统多窗",Modifier.weight(1.4f),click=windows)
            }
        }
    }
}

@Composable
private fun FieldBook(st:CabinState,details:()->Unit) {
    val hud by TidePanel.hud.collectAsState()
    val mix by CabinSoundEngine.mix.collectAsState()
    val blocked=st.mode==CabinMode.MR_DESK && st.cargo!=Cargo.FREE
    val action=when {
        hud.visit==ChartStage.PLOTTED -> "Retrieve"
        hud.selected -> "Orrery"
        else -> "Seed"
    }
    val hint=when {
        blocked->"轻点左窗收好藏品"
        hud.instruction.isEmpty()->"正在准备舱内物件"
        else->hud.instruction
    }
    val header=when {
        blocked->"航行收藏"
        hud.hand.isNotBlank()->hud.hand
        hud.visit==ChartStage.INSERTING->"轨道校准"
        st.mode==CabinMode.MR_DESK->"银河投影"
        else->"航线星图"
    }
    DeckCard("随航手记     /     星象仪",header) {
        Text(hint,color=SoftCyan,fontSize=30.sp,maxLines=1)
        if(!blocked && hud.instruction.isNotEmpty() && hud.visit!=ChartStage.INSERTING) {
            val label=when(action){"Seed"->"选取星核";"Orrery"->"送入星象仪";else->"取回星核"}
            DeckKey(label,label,Modifier.fillMaxWidth()){ TidePanel.action?.invoke(action) }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            DeckKey(if(mix.muted)"恢复" else "静音","切换全局静音",Modifier.weight(1f)){CabinSoundEngine.change{it.copy(muted=!it.muted)}}
            DeckKey("电台和收藏","展开电台",Modifier.weight(1.65f),click=details)
        }
    }
}

private val SectorId.chartName get()=when(this){
    SectorId.SATURN_RINGS -> "土星环"
    SectorId.SKYDOME_HANGAR -> "天穹 VII"
    SectorId.EUROPA_CANYON -> "欧罗巴"
    SectorId.BLACKHOLE_RUIN -> "戴森遗迹"
}
private val SectorId.chartJob get()=when(this){
    SectorId.SATURN_RINGS -> "出舱打捞"
    SectorId.SKYDOME_HANGAR -> "船坞交易"
    SectorId.EUROPA_CANYON -> "逆雪原"
    SectorId.BLACKHOLE_RUIN -> "蝶梦庭船坞"
}

/** Persistent independently movable instrument. The desk projection shares its selection. */
@Composable
private fun RouteWindow(st:CabinState,plan:ChartPlan,depart:()->Unit,instruments:()->Unit){
    val target=plan.target
    val here=st.fix.near
    DeckCard("星际航图    /    "+(here?.chartName?:"航行中"),
        if(target==null)"选择目的地" else target.chartName+"    "+st.fix.cue(target)){
        for(pair in SectorId.entries.chunked(2)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                for(sec in pair){
                    val selected=sec==target
                    val accent=when(sec){here->SoftCyan;target->WarmGold;else->TextPrimary}
                    val shape=RoundedCornerShape(18.dp)
                    Column(Modifier.weight(1f).clip(shape)
                        .background(if(selected)Color(0x4633291C) else CardBg)
                        .border(1.5.dp,accent.copy(alpha=if(selected||sec==here).85f else .18f),shape)
                        .semantics {contentDescription="查看航线 "+sec.chartName}
                        .clickable{ FlightChart.preview(sec) }.padding(15.dp)){
                        Text(sec.chartName,color=accent,fontSize=26.sp,fontWeight=FontWeight.Bold,maxLines=1)
                        Text(if(sec==here)"当前位置" else SystemMap.distance(st.fix.range(sec)),color=accent,fontSize=20.sp)
                    }
                }
            }
        }
        Text(if(target==null)"触碰桌上星体，或在此选航线" else
            target.targetFreqMhz.toString()+" MHz   ·   "+target.chartJob+"   ·   推至 75% 常规巡航",
            fontSize=22.sp,color=SoftCyan,maxLines=1)
        if(target!=null){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                DeckKey("只标记","锁定方向",Modifier.weight(1f)){FlightChart.order(Drive.PIN,target)}
                DeckKey("常规巡航","飞往"+target.chartName,Modifier.weight(1.35f),true){FlightChart.order(Drive.CRUISE,target)}
                DeckKey("跃迁","跃迁至"+target.chartName,Modifier.weight(1f),click=depart)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            DeckKey("仪表","航行仪表",Modifier.weight(1f),click=instruments)
            DeckKey("收起","收起星际航图",Modifier.weight(1f)){FlightChart.close()}
        }
    }
}
