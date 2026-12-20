package com.starcabin.spatial.content

import android.content.Context
import android.util.Log
import com.starcabin.spatial.model.V
import com.starcabin.spatial.model.DoorPose
import com.starcabin.spatial.model.RescueFlight
import com.starcabin.spatial.model.Expedition
import com.starcabin.spatial.model.legSpeech
import com.starcabin.spatial.model.RescueFlight.Leg
import com.starcabin.spatial.model.GateGesture
import com.starcabin.spatial.model.GatePinch
import com.starcabin.spatial.model.WakeSequence
import com.starcabin.spatial.model.CabinFit
import com.starcabin.spatial.model.FlightChart
import com.starcabin.spatial.model.Drive
import com.starcabin.spatial.model.SystemMap
import com.starcabin.spatial.model.RingFlight
import com.starcabin.spatial.model.GloveContact
import com.starcabin.spatial.model.HandLayers
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.light.ShadowFaceCullingMode
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.ImageBasedLightingSampleQuality
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.audio.CabinSfx
import com.starcabin.spatial.audio.CabinSoundEngine
import com.starcabin.spatial.kit.DeskSurface
import com.starcabin.spatial.kit.DeskSurfaceAnchor
import com.starcabin.spatial.kit.RoomMeshScanner
import com.starcabin.spatial.kit.SpatialHomeMuseumKit
import com.starcabin.spatial.kit.SpatialRoomAdaptiveShipKit
import com.starcabin.spatial.model.Cargo
import com.starcabin.spatial.model.PhaseClock
import com.starcabin.spatial.model.CabinMode
import com.starcabin.spatial.model.DeskRelic
import com.starcabin.spatial.model.ExplorationMode
import com.starcabin.spatial.model.RadioStation
import com.starcabin.spatial.model.SectorId
import com.starcabin.spatial.model.Site
import com.starcabin.spatial.model.canPlot
import com.starcabin.spatial.model.SpacePoint
import com.starcabin.spatial.model.point
import com.starcabin.spatial.model.WalkingDeck
import com.starcabin.spatial.model.CourtHand
import com.starcabin.spatial.model.DreamGarden
import com.starcabin.spatial.model.ReverseSnow
import com.starcabin.spatial.model.ShipRoomLayout
import com.starcabin.spatial.model.StarCabinStore
import com.starcabin.spatial.model.SurfaceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "StarCabinScene"
private val HIDDEN_POS = Vector3(0f, -500f, 0f)

internal fun Entity.tf(): TransformComponent? = components[TransformComponent::class.java]
internal fun Entity.place(p: Vector3) { tf()?.setPosition(p) }
internal fun Entity.scaleTo(s: Float) { tf()?.setScaleVector(Vector3(s, s, s)) }
internal fun Entity.scaleVec(sx: Float, sy: Float, sz: Float) { tf()?.setScaleVector(Vector3(sx, sy, sz)) }
internal fun Entity.rotEuler(rx: Float, ry: Float, rz: Float) { tf()?.setEulerAngles(EulerAngles(rx, ry, rz)) }

private data class WarpStreak(
    val entity: Entity,
    var x: Float,
    var y: Float,
    var z: Float,
    val speedMul: Float,
)

private data class WalkWaypoint(
    val pos: Vector3,
    val label: String,
)

private data class EuropaExcavationNode(
    val id: Int,
    val entity: Entity,
    val basePos: Vector3,
    var extracted: Boolean = false,
    var pulling: Boolean = false,
    var pullProgress: Float = 0f,
)

class StarCabinScene(
    private val context: Context,
    private val scope: CoroutineScope,
    private val haptic: (level: Int, freq: Int, durationMs: Int) -> Unit = { _, _, _ -> },
) {
    val stageRoot = Entity().apply { setName("StarCabinStageRoot"); components.set(TransformComponent()) }
    var deskAnchor: DeskSurfaceAnchor? = null
    var roomMeshScanner: RoomMeshScanner? = null
    var homeMuseumKit: SpatialHomeMuseumKit? = null
    var roomAdaptiveKit: SpatialRoomAdaptiveShipKit? = null
    var onLaunchRequested: (() -> Unit)? = null
    var onWarpSectorRequested: ((SectorId) -> Unit)? = null
    @Volatile var autoFollowHmdEnabled: Boolean = true
    @Volatile var allCoreModelsLoaded: Boolean = false; private set
    @Volatile var loadedModelCount: Int = 0; private set

    private val deskRoot = Entity().apply {
        setName("DeskRoot")
        components.set(TransformComponent().apply { setPosition(DeskSurfaceAnchor.DEFAULT_SEATED.center) })
    }
    private val shipVesselRoot = Entity().apply { setName("ShipVesselRoot"); components.set(TransformComponent()) }
    private val cockpitGroup = Entity().apply { setName("CockpitGroup"); components.set(TransformComponent()) }
    private val mrDeskGroup = Entity().apply { setName("MrDeskGroup"); components.set(TransformComponent()) }
    private val spaceGroup = Entity().apply { setName("SpaceExteriorGroup"); components.set(TransformComponent()) }
    private val walkableWorldRoot = Entity().apply { setName("WalkableWorldRoot"); components.set(TransformComponent()) }
    private val hangarEnvGroup = Entity().apply { setName("HangarEnvGroup"); components.set(TransformComponent()) }
    private val europaEnvGroup = Entity().apply { setName("EuropaEnvGroup"); components.set(TransformComponent()) }
    private val homeMuseumRoot = Entity().apply { setName("HomeMuseumRoot"); components.set(TransformComponent()) }

    private val vfxKit = StarCabinVfxKit(
        stageRoot = stageRoot,
        spaceGroup = spaceGroup,
        cockpitGroup = cockpitGroup,
        hangarEnvGroup = hangarEnvGroup,
        europaEnvGroup = europaEnvGroup,
        homeMuseumRoot = homeMuseumRoot,
    )

    private var desk: DeskSurface = DeskSurfaceAnchor.DEFAULT_SEATED
    private var iblEntity: Entity? = null
    private var iblComp: ImageBasedLightComponent? = null
    private var recenterFollowEntity: Entity? = null
    private var leftWindowEntity: Entity? = null
    private var rightWindowEntity: Entity? = null

    // Room-Adaptive Ship Layout smooth morph state
    private var curShipScaleX = 1.0f
    private var curShipScaleZ = 1.0f
    private var targetShipScaleX = 1.0f
    private var targetShipScaleZ = 1.0f
    private var curConsoleSpread = 1.0f
    private var targetConsoleSpread = 1.0f
    private var roomSafeDeckRing: Entity? = null

    // Thread-safe HMD & Bare-Hand Pinch tracking
    @Volatile private var latestHmdPos: Vector3? = null
    @Volatile private var latestHmdRot: Quat? = null
    // Hand callbacks can arrive halfway through a simulation step. Publish both
    // hands, bones, pinch and aim as one value and latch it once for the frame.
    private data class HandSample(val time:Long=0L,
        val joints:List<List<Vector3?>> = emptyList(),
        val left:Vector3?=null,val leftAmount:Float=0f,
        val right:Vector3?=null,val rightAmount:Float=0f,val aim:Vector3?=null)
    @Volatile private var pendingHands=HandSample()
    private var hands=HandSample()
    private val latestLeftPinchWorld get()=hands.left
    private val latestLeftPinchVal get()=hands.leftAmount
    private val latestRightPinchWorld get()=hands.right
    private val latestRightPinchVal get()=hands.rightAmount
    private val latestRightAimWorld get()=hands.aim

    private var leftPinchGrabbingThrottle = false
    private var leftPinchThrottleAnchorZ = 0f
    private var leftPinchThrottleBase = 0.5f
    private var rightPinchGrabbingStick = false
    private var rightPinchStickAnchorX = 0f
    private var rightPinchStickAnchorY = 0f

    private var stageOrigin = Vector3(0f, 0f, 0f)
    private var stageYawDeg = 0f
    private var autoAlignedOnce = false
    private var offAxisSec = 0f

    // Always-Resident Cockpit & Desk Entities
    private var fallbackDeskSlab: Entity? = null
    private var leftConsoleEntity: Entity? = null
    private var rightConsoleEntity: Entity? = null
    private var throttleEntity: Entity? = null
    private var flightStickEntity: Entity? = null
    private val projectedRings=mutableListOf<Pair<Entity,Float>>()
    private var orreryEntity: Entity? = null
    private var lanternEntity: Entity? = null
    private var radioEntity: Entity? = null

    // V7 Strict Per-Sector Exclusive Streamed Heavy 4K/2K Entities
    private var shipAftEntity: Entity? = null
    private val populations=listOf("near" to 2.0e6,"arm" to 9.0e6,"deep" to 3.0e7)
    private val stellar=mutableMapOf<String,Entity>()
    private var saturnEntity: Entity? = null
    private var passageIce: Entity? = null
    private val icePieces = mutableMapOf<String, Entity>()
    private var globe:GlacierView?=null
    private var lavaMoonEntity: Entity? = null
    private var skydomeExteriorEntity: Entity? = null
    private var blackholeEntity: Entity? = null

    // Three Cartesian stellar populations share the flight origin.
    // On-Demand Walkable Environments & Museum Handheld Tool
    private fun frameRoot(id:String)=Entity().apply{setName(id);components.set(TransformComponent())}
    private val geoPitch=frameRoot("InertialPitch")
    private val geoYaw=frameRoot("InertialYaw")
    private val pierRoot=frameRoot("StationAttachment")
    private val iceAnchor=frameRoot("LocalMeridian")
    private val iceGround=frameRoot("LocalZenith")
    private var pierModel:Entity?=null
    private val geoRoll=frameRoot("InertialRoll")
    private var padLights:Entity?=null
    private val courtRoot=frameRoot("DysonAttachment").apply{enabled=false}
    private val court=DreamGarden()
    private var courtView:CourtView?=null
    private val frostLog=context.getSharedPreferences("europa_frost_v1",Context.MODE_PRIVATE)
    private val frost=ReverseSnow(frostLog.getString("garden","").orEmpty())
    private var frostView:FrostView?=null
    private var walkingIce=false
    private var destination:SectorId?=null
    fun startCourt()=chooseDestination(SectorId.BLACKHOLE_RUIN)
    fun startFrost()=chooseDestination(SectorId.EUROPA_CANYON)
    private fun chooseDestination(id:SectorId){
        if(!rescueReady||rescueDone||!wake.finished||first.leg!=Leg.CALL)return
        destination=id
        rescuePod.enabled=false
        recenterFollowEntity?.apply{enabled=false;scaleTo(1f)}
        StarCabinStore.rescueLine("")
        StarCabinStore.setGateHint("")
        StarCabinStore.setSteer(0f,0f)
        StarCabinStore.setThrottle(0f)
        rescueDone=true
    }
    private suspend fun loadFrost(){
        if(frostView!=null)return
        val root=loadGlb("models/europa_frost.glb","EuropaFrost",shipYaw)?:return
        root.enabled=false
        try {
            frostView=FrostView(root)
            Log.i(TAG,"FROST_READY V62 nodes=68")
        }catch(e:IllegalArgumentException){
            Log.e(TAG,"FROST_BIND_FAILED",e)
            destroyEntity(shipYaw,root)
        }
    }
    // The local ice tangent has its origin directly below the parked pilot.
    // Keep the input transform identical to the rendered walking surface.
    private fun updateFrost(dt:Float){
        val view=frostView?:return
        val frame=walker.frame?:return
        val base=V(desk.center.x,-.10f,desk.center.z)
        view.root.place(Vector3(0f,0f,0f))
        fun point(p:Vector3)=V(p.x,p.y,p.z)-base
        val eye=stageEye()?.let(::point)?:return
        fun hand(i:Int):CourtHand?{
            if(!handsLive)return null
            val joints=handFrames.getOrNull(i)?:return null
            fun joint(id:Int):V?{
                val v=joints.getOrNull(id)?:return null
                if(abs(v.x)+abs(v.y)+abs(v.z)<.001f)return null
                return point(stagePoint(v))
            }
            return CourtHand(joint(5)?:return null,joint(10)?:return null,
                if(i==0)latestLeftPinchVal else latestRightPinchVal)
        }
        val berth=walker.offset(desk.center.y)
        val ship=V(-berth.x,desk.center.y+.10f-berth.y,-berth.z)
        val rev=frost.revision
        frost.tick(dt,if(handsLive)handTimestamp else -1L,frame,walker.elevation,eye,ship,hand(0),hand(1))
        if(frost.revision!=rev)frostLog.edit().putString("garden",frost.save()).apply()
        view.draw(frost,simTime)
        view.root.enabled=true
    }
    private suspend fun loadCourt(){
        if(courtView!=null)return
        val body=loadGlb("models/dyson_court.glb","DreamGarden",courtRoot)?:return
        val lamp=lampCarrier
        val memory=lamp?.let{loadGlb("models/dyson_memory.glb","CourtMemory",it)}
        if(lamp==null||memory==null){destroyEntity(courtRoot,body);return}
        memory.enabled=false
        memory.place(Vector3(0f,-.122f,-.019f))
        courtView=try{
            CourtView(body,memory).also{court.advance(0f);it.draw(court,simTime)}
        }catch(e:IllegalArgumentException){
            Log.e(TAG,"COURT_BIND_FAILED",e)
            destroyEntity(courtRoot,body);destroyEntity(lamp,memory);null
        }
        if(courtView!=null)Log.i(TAG,"COURT_READY V61 moths=20")
    }
    private fun courtHand(side:Int):CourtHand?{
        if(!handsLive)return null
        val joints=handFrames.getOrNull(side)?:return null
        fun point(i:Int):V?{
            val p=joints.getOrNull(i)?:return null
            if(!p.x.isFinite()||!p.y.isFinite()||!p.z.isFinite()||abs(p.x)+abs(p.y)+abs(p.z)<.001f)return null
            val q=courtRoot.convertPositionFrom(p,null)
            return V(q.x,q.y,q.z)
        }
        return CourtHand(point(5)?:return null,point(10)?:return null,
            if(side==0)latestLeftPinchVal else latestRightPinchVal).takeIf{it.valid}
    }
    private fun exploreCourt(elapsed:Float){
        val eye=stageEye()
        if(eye==null||courtView==null||!handsLive){
            walker.stopDrag();court.cancel()
        }
        if(eye!=null)walker.room(V(eye.x,eye.y,eye.z),V(desk.center.x,desk.center.y,desk.center.z))
        val owner=court.owner
        if(eye!=null&&courtView!=null&&handsLive){
            val l=courtHand(0)
            court.hands(handTimestamp,l,courtHand(1))
            // Locomotion is in tracking space, never in the moving dock frame.
            val drag=latestLeftPinchWorld?.let{stagePoint(it)}
            if(owner!=null||!court.canWalk||l==null||!l.shut||drag==null)walker.stopDrag()
            else walker.walk(elapsed,V(drag.x,drag.y,drag.z),latestLeftPinchVal)
        }
        if(owner!=court.owner)Log.i(TAG,"COURT_GRIP side="+court.owner)
        court.visit(walker.location)
        StarCabinStore.recordCourt(court)
    }
    private val walker=WalkingDeck()
    private var hangarEnvModel: Entity? = null
    private var europaEnvModel: Entity? = null
    private var hangarCounterHolo: Entity? = null
    private var hangarCounterPlaque: Entity? = null
    private var gravityExtractorEntity: Entity? = null
    private val europaNodes = mutableListOf<EuropaExcavationNode>()

    // Smooth Holographic Teleport & Sonar Rings + Hyper-Warp Tunnel
    private val teleportBeadNodes = mutableListOf<Entity>()
    private var teleportRingEntity: Entity? = null
    private var sonarWaveRingEntity: Entity? = null
    private val warpTunnelNodes = mutableListOf<WarpStreak>()

    private val relicEntities = mutableMapOf<DeskRelic, Entity>()
    private val relicPopTimers = mutableMapOf<DeskRelic, Float>()

    // Optical Textures
    private var texStarGlow: TextureResource? = null
    private var texHoloRing: TextureResource? = null
    private var texBeamCore: TextureResource? = null

    // Balanced Cinema Lighting
    private var softLight: TextureResource? = null
    private var gaugeLight: PointLightComponent? = null
    private var contactMask: TextureResource? = null
    private var lightMode = -1
    private var lightStep = -1
    private var lastBulbState:Boolean? = null
    private var edisonLight: PointLightComponent? = null
    private var tide:TideScene?=null
    private var tableReady=false
    private var lastTableFrame=0L
    // Tracking is world space. Use one rigid inverse for every hand, including preview gloves.
    private fun stagePoint(p:Vector3):Vector3 {
        val yaw=stageYawDeg*.01745329252f
        val x=p.x-stageOrigin.x; val z=p.z-stageOrigin.z
        return Vector3(cos(yaw)*x-sin(yaw)*z,p.y-stageOrigin.y,sin(yaw)*x+cos(yaw)*z)
    }
    private var lampCarrier:Entity?=null
    private var jarCarrier:Entity?=null
    private var lanternLight: PointLightComponent? = null
    private var crystalJarLight: PointLightComponent? = null
    private var sunKeyLight: DirectionalLightComponent? = null
    private var hangarBayLight: PointLightComponent? = null
    private var europaOutpostLight: PointLightComponent? = null

    private var curWalkPos=Vector3(0f,0f,0f)
    private var teleportArcTimer = 0f
    private var sonarPulseTimer = 0f
    private var dysonPulseTimer = 0f
    private val projection=NavigationProjector(::makeInteractable)
    private var publishClock=0f
    private var trekClock=0f
    private var pickReleased=false
    private var previousPick:SpacePoint?=null
    private val shipRoll=Entity().apply{ setName("RollFrame");components.set(TransformComponent()) }
    private val shipYaw=Entity().apply{setName("InertialFrame");components.set(TransformComponent())}
    private val shipPitch=Entity().apply{ setName("PitchFrame");components.set(TransformComponent()) }

    private val loadSlots = Semaphore(3)
    private val sectorStreamMutex = Mutex()
    private var simTime = 0f
    private var exteriorBlend = 0f
    private var launchAnimProgress = 1f
    private var launchAnimating = false
    private val transit=RingFlight(StarCabinStore.state.value.fix)
    private val suit=com.starcabin.spatial.model.SuitFlight()
    private var suitCrossing=false
    private var gangway=false
    private var outbound=false
    private class SaturnLayers(
        val clouds:Entity?, val inner:Entity?, val outer:Entity?
    ){
        fun update(w:RingFlight.Weather){
            clouds?.rotEuler(0f,w.clouds,0f)
            inner?.rotEuler(0f,w.spokes,0f)
            outer?.rotEuler(0f,w.outer,0f)
        }
    }
    private var deckWeather:SaturnLayers?=null
    private var portWeather:SaturnLayers?=null
    private fun Entity.bindWeather(label:String):SaturnLayers {
        val layers=SaturnLayers(subpart("ZonalClouds"),subpart("InnerSpokes"),subpart("OuterWake"))
        val count=listOfNotNull(layers.clouds,layers.inner,layers.outer,subpart("SolarPhase")).size
        Log.i(TAG,"SATURN_LAYERS $label count=$count")
        layers.update(transit.weather)
        return layers
    }
    private var stationRing:Entity?=null
    private var stationScope:Entity?=null
    private var portMoon:Entity?=null
    private var glacialLight:PointLightComponent?=null
    private var glacialSource:Entity?=null
    private var orbitalLighting=false
    private var lastPassTrace=-1
    private fun Entity.subpart(prefix:String):Entity? {
        if(getName().startsWith(prefix))return this
        for(c in getChildren())c.subpart(prefix)?.let{return it}
        return null
    }
    private var extractActiveTimer = 0f
    private var extractSourceStagePos = Vector3(3.0f, 0.3f, -6.5f)

    private val phaseClock = PhaseClock()

    private val portalParts = mutableMapOf<String, Entity>()
    private val strands = mutableListOf<Entity>()
    private var wristX = -.20f
    private var wristY = .54f
    private var haulSeconds = 0f
    private var latchStart: Float? = null
    private var latchSide = 0
    private var lift = 0f
    private val shelfPrizes = mutableMapOf<DeskRelic,Entity>()
    private val caseLight = PointLightComponent(Color4(1f,.694f,.358f,1f),0f,1.15f)
    private val catchLight = Entity().apply {
        setName("LidReflection")
        components.set(TransformComponent())
        components.set(caseLight)
    }
    private var lidAngle = 0f
    private var opening = 0f
    private var phaseOwnsInput = false
    private val crate = Entity().apply { setName("Interact_Salvage"); components.set(TransformComponent()) }

    // Emulator camera output excludes the OS hand layer. Never draw over headset passthrough.
    private val captureHands = android.os.Build.HARDWARE == "ranchu"
    private val gloves = arrayOfNulls<FlightWear>(2)
    private val handFrames get()=hands.joints
    // World space for the projection; the desk may independently be recentered.
    val roomLightRoot=Entity().apply {setName("RoomStarlight");components.set(TransformComponent())}
    private val meridian=MeridianWatch()
    private val usingWatch get()=meridian.closeToCatch||meridian.playing||gateGesture.active

    private val wakeRoot=frameRoot("HomeAwakening").apply { enabled=false }
    private val wake=WakeSequence()
    private val parts=hashMapOf<String,Entity>()
    private var ignitionRequested=false
    private var concealed=false
    private var deskResolved=false
    private var classicHull:Entity?=null
    private var classicSeat:Entity?=null
    private var bridge=false
    private val cabinWash=PointLightComponent(Color4(1f,.50f,.185f,1f),0f,3.55f)
    private val waking get()=concealed && !wake.finished
    fun armOpening(){ concealed=true }

    private suspend fun loadOpening() {
        val model=loadGlb("models/wake_kit.glb","WakeAssembly",wakeRoot)
        originalWake=model
        val names=listOf("Socket","Plunger","Brow","Header","Inlay","Fuse0","Fuse1","Fuse2","Fuse3",
            "RailL","RailR","RamL","RamR","LeafL0","LeafL1","LeafL2","LeafR0","LeafR1","LeafR2")
        for(key in names)model?.subpart(key)?.let{parts[key]=it}
        if(parts.size!=names.size) {
            Log.w(TAG,"Wake kit incomplete, restoring MR desk: "+parts.keys)
            concealed=false
            syncVisibilityToState()
            return
        }
        parts["Switch"]=frameRoot("Interact_Awake").also {
            wakeRoot.addChild(it)
            it.place(Vector3(WakeSequence.X,.024f,WakeSequence.Z))
            makeInteractable(it,.034f)
        }
    }

    private fun animateShell() {
        val t=wake.time
        val x=WakeSequence.X
        val z=WakeSequence.Z
        for(i in 0..3) parts["Fuse$i"]?.apply {
            enabled=wake.age>.38f+.247f*i && wake.age<2.33f
            place(Vector3(x,0f,z))
        }
        parts["Switch"]?.enabled=wake.available
        for(key in listOf("Socket","Plunger"))parts[key]?.apply {
            enabled=wake.lift>.004f
            scaleVec(1f,wake.lift.coerceAtLeast(.001f),1f)
            place(Vector3(x,if(key=="Plunger") -WakeSequence.TRAVEL*wake.depth else 0f,z))
        }
        val front=-CabinFit.FRONT-.62f*(1f-WakeSequence.ramp(t,.42f,2.36f))
        // Keep all six shutter leaves registered to the same aperture as RoomProjection.
        // No stretch or translation is applied to the desk, the hands or the room.
        val fx=desk.frameX;val fy=desk.frameY
        val lift=.8f*(1f-fy)
        parts["Brow"]?.apply{enabled=t>.35f; scaleVec(fx,fy,1f); place(Vector3(0f,lift,front))}
        val fit=WakeSequence.ramp(t,1.04f,2.55f)
        parts["Header"]?.apply{
            enabled=fit>.001f
            scaleVec(fx,fy,1f)
            place(Vector3(0f,lift+desk.headerRise*(1f-fit),front))
        }
        parts["Inlay"]?.apply{
            enabled=t>.38f
            place(Vector3(0f,-.047f*(1f-WakeSequence.ramp(t,.38f,1.27f)),0f))
        }
        for(s in intArrayOf(-1,1)){
            val tag=if(s<0)"L" else "R"
            parts["Ram$tag"]?.apply {
                enabled=t>.35f
                scaleVec(fx,fy,1f)
                place(Vector3(s*1.65f*fx,lift+1.53f*fy,front+.23f))
                rotEuler(0f,0f,-s*24.35f*wake.open)
            }
            parts["Rail$tag"]?.apply {
                enabled=wake.console>.001f
                place(Vector3(0f,-.046f*(1f-wake.console),0f))
            }
            for(j in 0..2)parts["Leaf$tag$j"]?.apply {
                enabled=t>.35f
                scaleVec(fx,fy,1f)
                place(Vector3(s*wake.leaf(j)*fx,.8f,front-.03f-.105f*j))
            }
        }
    }

    private fun advanceOpening(dt:Float):Boolean {
        if(!concealed)return false
        val visible=parts.containsKey("Switch") && (deskResolved || simTime>3.2f || ignitionRequested)
        if(!wake.finished && visible) {
            fun finger(i:Int):V? {
                if(!handsLive || !wake.available || (usingWatch && !wake.waiting))return null
                val point=handFrames.getOrNull(i)?.getOrNull(10)?:return null
                if(abs(point.x)+abs(point.y)+abs(point.z)<.001f)return null
                return runCatching{deskRoot.convertPositionFrom(point,null)}.getOrNull()?.let{V(it.x,it.y,it.z)}
            }
            val age=wake.age
            val t=wake.time
            if(ignitionRequested && wake.available)wake.tap()
            wake.advance(dt,finger(0),finger(1),voyage3d.deckReady)
            if(wake.waiting && age<6.3f && wake.age>=6.3f)CabinSoundEngine.play(CabinSfx.AWAKE_REQUEST)
            if(t<0f && !wake.waiting){
                CabinSoundEngine.stopWakeRequest()
                CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
                haptic(68,135,35)
                StarCabinStore.setMode(CabinMode.SPACE_CRUISE,"住宅伪装解除中")
                syncVisibilityToState()
            }
            if(t<.48f && wake.time>=.48f)CabinSoundEngine.play(CabinSfx.ROOM_MORPH)
            if(t<6.25f && wake.time>=6.25f)CabinSoundEngine.play(CabinSfx.AWAKE_CAPTAIN)
            if(!wake.waiting) StarCabinStore.updateLaunchProgress(wake.open)
            animateShell()
        }
        val st=StarCabinStore.state.value
        bridge=st.mode==CabinMode.SPACE_CRUISE && st.explorationMode==ExplorationMode.IN_COCKPIT &&
            !st.exteriorView && !st.dockVolumeReady && !suitCrossing && !gangway
        if(!rescueReady||rescueDone||!wake.finished)wakeRoot.enabled=visible && (wake.waiting || bridge)
        cabinWash.intensity=if(bridge && st.edisonLit)185f*WakeSequence.ramp(wake.time,1.4f,3.1f) else 0f
        classicHull?.enabled=!bridge
        classicSeat?.enabled=!bridge
        shipAftEntity?.enabled=!bridge
        if(waking){
            leftWindowEntity?.enabled=false
            rightWindowEntity?.enabled=false
            recenterFollowEntity?.enabled=false
            homeMuseumRoot.enabled=false
            crate.enabled=false
            portalParts["wreck"]?.enabled=false
        }
        if(wake.waiting || !allCoreModelsLoaded){
            shipRoll.enabled=false
            if(rescueReady && rescueDone && wake.finished){
                shipVesselRoot.enabled=bridge
                projectedRings.forEach { (part,speed) -> part.rotEuler(0f,simTime*speed,0f) }
            } else if(!rescueReady||!wake.finished)shipVesselRoot.enabled=false
            return true
        }
        if(bridge) {
            mrDeskGroup.enabled=true
            portalParts["port"]?.enabled=false
            portalParts["planet"]?.enabled=false
            fallbackDeskSlab?.enabled=!st.deskDetected
        } else if(st.mode==CabinMode.SPACE_CRUISE)mrDeskGroup.enabled=false
        return false
    }

    private val cabinet=context.getSharedPreferences(
        if(com.starcabin.spatial.BuildConfig.DEBUG && android.os.Build.SUPPORTED_ABIS.any{it.startsWith("x86")} && java.io.File(context.filesDir,"qa-fresh-v87").isFile)
            "starcabin.field.test."+android.os.Process.myPid() else "starcabin.field.v87",android.content.Context.MODE_PRIVATE)
    private var lastHeight=.08f
    private var wasLaunching=false
    private val silverLift=com.starcabin.spatial.model.SilverLift()
    private val story=Expedition().apply{
        emit={CabinSoundEngine.narrate(it)}
        trip.finds.addAll(cabinet.getStringSet("finds",emptySet()).orEmpty().sorted())
        trip.dug.addAll(cabinet.getStringSet("dug",emptySet()).orEmpty())
        loadInventory(cabinet.getString("inventory","").orEmpty())
        restoreFinds()
    }
    private var savedCount=story.trip.finds.size
    private var savedEpoch=-1
    private var savedInventory=""
    private val voyage3d=ExpeditionView(story,context)
    private val ascent=com.starcabin.spatial.model.EarthAscent().apply {
        period=when(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)){
            in 7..16->0
            5,6,17,18->1
            else->2
        }
    }
    private var originalWake:Entity?=null
    private var orbitCall=false
    private var inLaunch=false
    private var reportedIgnition=false
    private fun startClimb(){android.util.Log.i("StarCabinBoot","THROTTLE");if(wake.finished&&!ascent.orbit){ascent.power=1f;inLaunch=true}}
    private val roomLabels=listOf("客厅","书房","卧室","空房")
    private val skyLabels=listOf("晴空白天","落日黄昏","城市夜景")
    private fun climbTick(dt:Float,eye:Vector3,yaw:Float){
        if(!reportedIgnition){reportedIgnition=true;Log.i(TAG,"IGNITION_AVAILABLE")}
        val cue=ascent.step(dt,story.talking)
        if(cue!=null&&!story.talking)story.speak(cue)
        if(ascent.orbit&&!story.talking){orbitCall=true;inLaunch=false;return}
        val labels=if(story.talking||inLaunch)emptyList() else listOf("点火升空","切换房间","切换时段")
        val status=if(inLaunch)"爬升高度 "+(ascent.height*100).toInt()/100f+" km / 85 km"
            else roomLabels[voyage3d.home.room]+" · "+skyLabels[ascent.period]+"　推动左侧油门升空"
        voyage3d.placePanel(eye,yaw,true)
        expeditionUi.value=story.epoch to Expedition.View("地球　·　上海",story.line().ifBlank{status},labels,if(story.talking)status else "")
    }
    internal val expeditionUi=kotlinx.coroutines.flow.MutableStateFlow(0 to Expedition.View())
    private val actions=java.util.concurrent.ConcurrentLinkedQueue<Pair<Int,String>>()
    internal fun expeditionAction(stamp:Int,key:String){actions.add(stamp to key)}
    private var quickPort=false
    private var queuedDestination:String?=null
    @Volatile private var startJourney=false
    private var resumePod=false
    private var resumeMuseum=false
    private var suspendedLayers=emptyList<Entity>()
    private fun showJourney(eye:Vector3,yaw:Float){
        if(voyage3d.active)return
        // These scene roots are siblings of stageRoot. Preserve the caller’s MR and rescue state.
        suspendedLayers=listOf(roomLightRoot,roomGate.root,meridian.root,rescueIce).filter{it.selfEnabled}
        Log.i(TAG,"V87_PARK "+suspendedLayers.joinToString{it.getName().orEmpty()})
        suspendedLayers.forEach{it.enabled=false}
        resumePod=rescuePod.enabled;rescuePod.enabled=false
        recenterFollowEntity?.enabled=false
        stageRoot.enabled=false
        stageRoot.place(HIDDEN_POS)
        deskRoot.enabled=false
        resumeMuseum=homeMuseumRoot.enabled;homeMuseumRoot.enabled=false
        voyage3d.open(eye,yaw);startJourney=false;story.open()
    }
    private var horizonTime=0f
    private fun journeyTick(elapsed:Float):Boolean{
        val dt=elapsed.coerceIn(0f,.125f)
        val eye=latestHmdPos?:return voyage3d.active
        val f=latestHmdRot?.rotateVector(Vector3(0f,0f,-1f))?:return voyage3d.active
        val yaw=atan2(-f.x,-f.z)
        val port=story.port.takeIf { voyage3d.active }
        val state=StarCabinStore.state.value
        val space=port!=null || (voyage3d.home.loaded && (!rescueDone||state.mode==CabinMode.SPACE_CRUISE))
        val glass=if(port!=null)(!story.trip.active||story.trip.aboard)&&port!=Expedition.Port.BAR&&port!=Expedition.Port.SHOP
            else if(rescueDone)bridge else first.leg !in Leg.OUT..Leg.HOME
        voyage3d.environment(eye,stageYawDeg*.017453293f,space,glass,wake.finished&&!rescueDone)
        voyage3d.openingPanel(if(wake.finished)simTime else wake.time,glass&&!rescueDone)
        // The Earth limb remains visible while listening to the orbital relay.
        val nearEarth=space&&port==null&&!rescueDone&&first.leg==Leg.CALL
        val launch=nearEarth&&!ascent.orbit
        val speed=if(elapsed>.0001f)(ascent.height-lastHeight)*1000f/elapsed else 0f
        lastHeight=ascent.height
        voyage3d.skyFrame(ascent.height,if(launch)ascent.period else -1,dt,speed,simTime)
        if(launch){
            sunKeyLight?.intensity=0f
            iblComp?.intensityExponent=kotlin.math.log2(.54f*voyage3d.exposure)
        }else if(wasLaunching){
            lightMode=-1;lightAtDesk(state)
            if(port==null)iblComp?.intensityExponent=-.33f
        }
        wasLaunching=launch
        if(launch||port!=null){
            for(side in 0..1){
                val point=if(side==0)latestLeftPinchWorld else latestRightPinchWorld
                val amount=if(side==0)latestLeftPinchVal else latestRightPinchVal
                val command=voyage3d.grip(side,if(handsLive&&glass&&!story.talking)point else null,amount,dt)?:continue
                if(side==1&&story.flying)continue
                if(launch){
                    if(command=="推进"&&wake.finished)startClimb()
                    if(command=="制动"&&inLaunch){ascent.power=0f;inLaunch=false}
                }else{
                    val keys=story.view().controls
                    val options=when(command){
                        "推进"->listOf("推进","升空","向前")
                        "制动"->listOf("制动","悬停","向后")
                        "向左"->listOf("向左","左转")
                        "向右"->listOf("向右","右转")
                        "上升"->listOf("上升","升高")
                        else->listOf("下降","降低")
                    }
                    options.firstOrNull{it in keys}?.let{story.act(it)}
                }
            }
            val power=voyage3d.driveAxes(if(launch)ascent.power else null)
            if(launch&&power!=null&&wake.finished){
                ascent.power=power
                inLaunch=power>.02f
            }
        }else voyage3d.releaseControls()
        originalWake?.enabled=!voyage3d.home.loaded
        if(glass)voyage3d.home.draw(wake.time,port==Expedition.Port.HOME&&story.folded)
        if(port==Expedition.Port.ANCHOR){
            horizonTime+=dt
            val pull=(story.calibration/1.85f).coerceIn(0f,1f)
            voyage3d.earth?.pull=pull*pull*(3-2*pull)
            voyage3d.earth?.update(true,horizonTime,simTime,-1)
        }else horizonTime=0f
        if(port==Expedition.Port.DARK){
            voyage3d.earth?.apply{driftX=story.x;driftY=story.y;update(true,story.z,story.clock,-2)}
        }else if(port!=Expedition.Port.ANCHOR)voyage3d.earth?.update(nearEarth,ascent.height,simTime,ascent.period)
        CabinSoundEngine.score(when(port){
            Expedition.Port.BAR,Expedition.Port.SHOP->"bgm_alien_bar"
            Expedition.Port.RACE->"bgm_space_race"
            Expedition.Port.ANCHOR,Expedition.Port.DARK->"tidal_organ"
            Expedition.Port.REST,Expedition.Port.HOME->"bgm_milkyway_dawn"
            null->if(rescueDone)null else if(first.leg==Leg.CALL)"bgm_earth_ascent" else "bgm_cabin_cruise"
            else->"bgm_cabin_cruise"
        })
        story.tickSpeech(dt,CabinSoundEngine.speaking(story.current))
        if(port==Expedition.Port.REST && story.crew && !story.preview && !story.talking && handsLive){
            val midpoint=palms(android.os.SystemClock.elapsedRealtime()-handTimestamp)
                ?.let(voyage3d::silverOffset)?.let { V(it.x,it.y,it.z) }
            if(silverLift.sample(handTimestamp,midpoint))story.act("捧起银绒")
        }else silverLift.reset()
        if(startJourney&&voyage3d.ready&&!story.talking)showJourney(eye,yaw)
        while(true){
            val (stamp,key)=actions.poll()?:break
            if(key=="停止移动"){story.trip.held="";continue}
            if(stamp!=story.epoch||story.talking)continue
            if(!voyage3d.active&&concealed&&!rescueDone&&lastLeg==null){
                when(key){
                    "切换房间"->voyage3d.home.switchRoom()
                    "切换时段"->ascent.period=(ascent.period+1)%3
                    "点火升空"->startClimb()
                    "启动星舱"->{ignitionRequested=true;quickPort=false;wake.tap()}
                    "前往星港"->{quickPort=true;ignitionRequested=true;wake.tap()}
                    "继续首航","返回驾驶舱"->{quickPort=false;queuedDestination=null}
                    else->if(quickPort&&wake.finished&&story.port==Expedition.Port.MAP&&key in story.view().controls)queuedDestination=key
                }
            }
            else if(voyage3d.active)story.act(key,stamp)
            else if(!rescueDone&&first.leg==lastLeg&&key==first.panelAction){
                rescueTap()
            }
            else if(first.leg==Leg.CALL && !rescueDone && lastLeg==Leg.CALL){
                when(key){
                    "首航救援"->rescueTap()
                    "远征星图"->if(voyage3d.ready)showJourney(eye,yaw)
                    "蝶梦庭"->startCourt()
                    "逆雪原"->startFrost()
                }
            }
        }
        if(!voyage3d.active&&quickPort&&voyage3d.ready&&wake.finished&&!story.talking){
            quickPort=false;showJourney(eye,yaw)
            val destination=queuedDestination
            queuedDestination=null
            if(destination!=null&&!story.talking&&destination in story.view().controls)story.act(destination)
        }
        if(!voyage3d.active&&wake.finished&&!quickPort&&!rescueDone&&!orbitCall){
            climbTick(elapsed,eye,yaw)
            return false
        }
        if(!voyage3d.active&&concealed&&!rescueDone&&lastLeg==null&&(quickPort||!wake.finished||!rescueReady)){
            val status=when{
                voyage3d.failed&&!voyage3d.deckReady->"驾驶舱载入失败，请重新启动"
                voyage3d.failed->"星港资源未能完整载入 · 可继续首航"
                quickPort->queuedDestination?.let{"正在准备航线 · $it"}?:"正在准备星港航线"
                wake.waiting&&!ignitionRequested->roomLabels[voyage3d.home.room]+" · "+skyLabels[ascent.period]+"　触碰亮键启动"
                !wake.finished->"正在展开驾驶舱"
                else->"正在接收欧罗巴救援坐标"
            }
            val keys=when{
                quickPort&&wake.finished&&!story.talking&&story.port==Expedition.Port.MAP->story.view().controls
                quickPort->listOf("继续首航")
                !ignitionRequested&&wake.waiting->listOf("启动星舱","前往星港","切换房间","切换时段")
                else->listOf("前往星港")
            }
            voyage3d.placePanel(eye,yaw)
            expeditionUi.value=story.epoch to Expedition.View("星舱枕梦　·　地球出发",status,keys,"已装载 "+loadedModelCount+" 组场景资源")
            return false
        }
        if(!voyage3d.active){
            voyage3d.panel.enabled=false
            return false
        }
        fallbackDeskSlab?.enabled=false
        if(story.leave){
            suspendedLayers.forEach{it.enabled=true};suspendedLayers=emptyList()
            voyage3d.close();lightMode=-1;iblComp?.intensityExponent=-.33f;stageRoot.place(stageOrigin);stageRoot.enabled=true;deskRoot.enabled=true;homeMuseumRoot.enabled=resumeMuseum;rescuePod.enabled=resumePod
            actions.clear();return false
        }
        story.fly(dt);voyage3d.frame(dt)
        val env=when(story.port){Expedition.Port.BAR,Expedition.Port.SHOP->.24f;else->if(story.trip.active&&!story.trip.aboard).397f else .54f}
        iblComp?.intensityExponent=kotlin.math.log2(env*voyage3d.exposure)
        if(savedEpoch!=story.epoch||savedCount!=story.trip.finds.size){
            savedEpoch=story.epoch
            val record=story.inventory()
            if(savedCount!=story.trip.finds.size||record!=savedInventory){
                cabinet.edit().putStringSet("finds",story.trip.finds.toSet())
                    .putStringSet("dug",story.trip.dug.toSet()).putString("inventory",record).apply()
                savedCount=story.trip.finds.size
                savedInventory=record
            }
        }
        voyage3d.placePanel(eye,yaw)
        expeditionUi.value=story.epoch to story.view()
        return true
    }
    private val first=RescueFlight()
    @Volatile private var rescueReady=false
    @Volatile private var rescueDone=false
    private val rescueSky=frameRoot("RelayOrbit").apply{enabled=false}
    private val rescueIce=frameRoot("EuropanSurface").apply{enabled=false}
    private val rescuePod=frameRoot("SilverCompanion").apply{enabled=false}
    private var silverHead:Entity?=null
    private var silverChest:Entity?=null
    private var silverTail:Entity?=null
    private var silverEars=listOf<Entity?>()
    private var silverEyes=listOf<Entity?>()
    private var silverPaws=listOf<Entity?>()
    private var iceEye:Vector3?=null
    private var iceHeading=0f
    private var cradle:Vector3?=null
    private var silverWatch:Entity?=null
    private var rescueNight:NightField?=null
    private var rescuePlanet:Entity?=null
    private var station:Entity?=null
    private var vista:Entity?=null
    private var doorLock:DoorPose?=null
    private var lastLeg:Leg?=null
    private val atDoor get()=first.leg==Leg.WATCH||first.leg==Leg.DOOR
    fun rescueTap():Boolean{
        if(!rescueReady||!wake.finished||rescueDone)return false
        if(story.talking||voyage3d.active||first.leg!=lastLeg)return true
        if(first.leg==Leg.DOOR && (gateGesture.fixed==null||gateGesture.active))return true
        if(first.leg==Leg.DOOR)doorLock=gateGesture.fixed
        first.act()
        return true
    }
    private suspend fun streamRescue(watch:kotlinx.coroutines.Job){
        rescueNight=NightField(rescueSky)
        rescuePlanet=loadGlb("models/space_saturn_cinema.glb","RelaySaturn",rescueSky,false)
        rescuePlanet?.place(Vector3(-180f,110f,-565f))
        // StellarSky already tracks the pilot through the relay.
        station=loadGlb("models/ring_wreck.glb","RelayBuoy",rescueSky)
        station?.scaleTo(.42f)
        station?.place(Vector3(0f,1f,-128f))
        val terrain=loadGlb("models/meridian_ice.glb","IcePass",rescueIce)
        val lander=loadGlb("models/trophy_voyager_probe_stand.glb","Interact_Lander",rescueIce)?.apply{
            place(Vector3(-.15f,0f,-4.14f));scaleTo(1.52f);makeInteractable(this,.74f)
        }
        val pod=loadGlb("models/silver.glb","Interact_Rescue",rescuePod)
        pod?.let{
            makeInteractable(it,.105f)
            // The exported origin is between the paws. Follow the animated head itself.
            silverHead=it.subpart("Look");silverChest=it.subpart("Breath");silverTail=it.subpart("Plume")
            silverHead?.let{head->makeInteractable(head,.095f)}
            silverEars=listOf(it.subpart("FanL"),it.subpart("FanR"))
            silverEyes=listOf(it.subpart("BlinkL"),it.subpart("BlinkR"))
            silverPaws=listOf(it.subpart("PawL"),it.subpart("PawR"))
        }
        silverWatch=loadGlb("models/meridian.glb","IceWatch",rescueIce)?.apply{
            place(Vector3(.1f,.044f,-3.77f));rotEuler(-72f,12f,0f);enabled=false
        }
        watch.join()
        if(terrain==null||lander==null||pod==null||vista==null){
            Log.e(TAG,"CHAPTER_MISSING");rescueDone=true;return
        }
        rescueReady=true
        scope.launch{loadTrackedHands()}
        Log.i(TAG,"CHAPTER_READY")
        while(!rescueDone)delay(100)
        rescueIce.enabled=false
        destroyEntity(rescueIce,terrain);destroyEntity(rescueIce,lander);destroyEntity(rescueIce,silverWatch);silverWatch=null
        // Leave the orbit visible until the free flight sky can take over.
        // Loading the MR desk during the expedition can expose child meshes before parenting.
        while(startJourney||voyage3d.active)delay(100)
    }
    private fun silverPose(t:Float,sleep:Float,held:Float){
        silverHead?.rotEuler(-12f+sleep*45f,7f*sin(t*1.4f),7f*sin(t*1.28f)+held*14f-sleep*18f)
        silverHead?.place(Vector3(0f,.135f+.002f*sin(3f*t)-sleep*.061f,.012f+sleep*.033f))
        silverChest?.scaleVec(1f,1f+.027f*sin(t*(3.5f-sleep)),1f)
        silverTail?.rotEuler(0f,7f*sin(t*3f)*(1f-sleep),0f)
        silverEars.forEachIndexed{i,e->
            val s=if(i==0)-1f else 1f
            e?.rotEuler(0f,s*9f*sin(t*2.2f+i),s*(10f*sin(t*2.45f+i)-32f*sleep))
            val blink=maxOf(sleep,(cos(t*1.9f).coerceAtLeast(0f)).pow(164f))
            silverEyes[i]?.apply {
                enabled=blink<.91f
                scaleVec(1f,(1f-blink).coerceAtLeast(.025f),1f)
            }
            silverPaws[i]?.rotEuler((if (i==0) -8f else -21f)*held+6f*sin(t*2f+i),0f,s*(2f-4f*held))
        }
    }

    private fun palms(age:Long):Vector3?{
        if(age !in 0L..89L)return null
        val a=handFrames.getOrNull(0)?.getOrNull(12)?:return null
        val b=handFrames.getOrNull(1)?.getOrNull(12)?:return null
        val d=V(a.x-b.x,a.y-b.y,a.z-b.z).length()
        if(d !in .065f.. .225f||abs(a.y-b.y)>.09f)return null
        return Vector3((a.x+b.x)*.5f,(a.y+b.y)*.5f+.012f,(a.z+b.z)*.5f)
    }

    private fun flyRescue(age:Long,dt:Float){
        val eye=latestHmdPos?:return
        val rot=latestHmdRot?:return
        val f=rot.rotateVector(Vector3(0f,0f,-1f))
        val yaw=atan2(-f.x,-f.z)
        val r=first
        if(atDoor)updateGate(true,age,dt)
        val open=gateGesture.fixed!=null&&!gateGesture.active&&meridian.action.unfolded&&!meridian.action.busy&&(!previewOnEmulator||!meridian.playing)
        val waiting=story.talking&&(r.leg==Leg.WATCH||r.leg==Leg.DOOR||r.leg==Leg.RELEASE&&r.seconds>2.2f)
        // A transient scan has no confirmed door pose. Hold the current prompt until it finishes.
        if(!waiting&&!(r.leg==Leg.DOOR&&gateGesture.waitingForScan))r.tick(dt,open,story.talking)
        val palms=palms(age)
        if(r.leg==Leg.DOOR&&open&&palms!=null&&r.seconds>.6f)rescueTap()

        val leg=r.leg
        if(lastLeg!=leg){
            Log.i(TAG,"CHAPTER_$leg")
            lastLeg=leg
            if(story.talking)story.clearSpeech()
            if(leg==Leg.CALL)story.speak("CALL") else story.legSpeech(leg)
            if(leg==Leg.JUMP){iceEye=Vector3(eye.x,eye.y,eye.z);iceHeading=yaw}
            if(leg==Leg.OUT)releaseFlightHands()
            if(leg==Leg.RELEASE||leg==Leg.ONLINE) {
                CabinSoundEngine.play(CabinSfx.STAR_CATCH);haptic(52,102,25)
            }
        }
        if(leg==Leg.FREE){
            roomLightRoot.enabled=true
            Log.i(TAG,"CHAPTER_COMPLETE")
            story.rescue();startJourney=true
            StarCabinStore.rescueLine("");StarCabinStore.setGateHint("")
            recenterFollowEntity?.enabled=false
            recenterFollowEntity?.scaleTo(1f)
            rescueDone=true
            return
        }
        val progress=when(leg){Leg.CALL->0f;Leg.APPROACH->WakeSequence.ramp(r.seconds,0f,6f);else->1f}
        val warp=if(leg==Leg.JUMP)WakeSequence.ramp(r.seconds,0f,5f) else if(leg>Leg.JUMP)1f else 0f
        voyage3d.world.enabled=false
        station?.place(Vector3(-4.4f-75f*warp,1.1f,-128f+114f*progress+48f*warp))
        station?.enabled=leg!=Leg.CALL&&warp<.9f
        rescuePlanet?.enabled=leg!=Leg.CALL&&warp<.71f
        val origin=iceEye?:eye
        val n=V(sin(iceHeading),0f,cos(iceHeading))
        val descent=when(leg){Leg.DESCENT->WakeSequence.ramp(r.seconds,0f,6f);else->if(leg>=Leg.LANDED)1f else 0f}
        val travel=if(leg>=Leg.HOME)1f else r.distance
        val floor=origin.y-1.32f-9f*(1f-descent)+.98f*travel
        val ox=origin.x+n.x*3.09f*travel
        val oz=origin.z+n.z*3.09f*travel
        val returning=leg==Leg.HOME
        val p=doorLock
        val icy=leg in Leg.OUT..Leg.CARRY||returning&&r.distance>.42f
        rescueIce.place(Vector3(ox,floor,oz))
        rescueIce.rotEuler(0f,iceHeading*57.29578f,0f)
        rescueIce.enabled=warp>.68f&&leg<Leg.DOCK&&(!returning||icy)
        silverWatch?.enabled=leg==Leg.RELEASE
        vista?.enabled=!icy
        if(leg>=Leg.CARRY&&p!=null){
            val direction=V(sin(p.yaw),0f,cos(p.yaw))
            val gap=V(eye.x,eye.y,eye.z)-p.center
            val from=(gap.x*direction.x+gap.z*direction.z).coerceAtLeast(.25f)
            val step=(1f-r.distance)*(from+.95f)
            roomGate.show(if(leg<=Leg.HOME)p.copy(center=p.center+direction*step)else null,false,simTime,texBeamCore?:texStarGlow)
            meridian.menuPress=false;meridian.hide()
        }
        if(leg>=Leg.DOCK){
            if(meridian.action.unfolded&&!meridian.action.busy)meridian.action.toggle()
            meridian.action.advance(dt);gateGesture.closeDoor()
        }
        val lift=when(leg){Leg.CARRY->WakeSequence.ramp(r.seconds,0f,1.2f);else->if(leg>=Leg.HOME)1f else 0f}
        val settle=if(leg==Leg.ONLINE)WakeSequence.ramp(r.seconds,0f,1.36f) else 0f
        val sleep=if(leg==Leg.ONLINE)WakeSequence.ramp(r.seconds,1.25f,2.8f) else 0f
        val hop=if(leg==Leg.OUT)abs(sin(travel*12f))*.044f else 0f
        val ground=Vector3(ox-n.x*3.69f,floor+.007f+hop,oz-n.z*3.69f)
        val offset=rot.rotateVector(Vector3(0f,-.19f,-.46f))
        if(leg==Leg.BEACON&&!story.talking&&age in 0L..89L){
            for(side in 0..1){
                val tip=handFrames.getOrNull(side)?.getOrNull(10)?:continue
                val touch=V(tip.x-ground.x,tip.y-ground.y,tip.z-ground.z)
                val face=V(.012f*n.x,.135f+.002f*sin(3f*simTime),.012f*n.z)
                if((touch-face).length()<=.095f||(touch-V(0f,.064f,0f)).length()<=.082f){
                    rescueTap()
                    break
                }
            }
        }
        if(palms!=null)cradle=palms
        val held=cradle?:Vector3(eye.x+offset.x,eye.y+offset.y,eye.z+offset.z)
        val dock=rescuePodTarget()
        fun coord(a:Float,b:Float,c:Float)=((1f-lift)*a+lift*b)*(1f-settle)+c*settle
        rescuePod.place(Vector3(coord(ground.x,held.x,dock.x),coord(ground.y,held.y,dock.y)+.092f*sin(lift*3.14159f),coord(ground.z,held.z,dock.z)))
        rescuePod.rotEuler(0f,iceHeading*57.29578f,0f)
        rescuePod.enabled=leg>=Leg.OUT
        silverPose(simTime,sleep,lift*(1f-settle))
        wakeRoot.enabled=!icy
        shipVesselRoot.enabled=!icy
        roomLightRoot.enabled=!icy
        if(!icy)roomInput(StarCabinStore.state.value)
        StarCabinStore.rescueLine(if(atDoor&&meridian.seeking)"门前空间不足，请面向空地再按" else r.line)
        val instruction=when{
            atDoor&&meridian.seeking->"请扫视地面，朝向空地后重新按扣"
            leg==Leg.WATCH&&meridian.floating->"轻点星盘右侧的月牙扣，打开星门"
            leg==Leg.DOOR&&meridian.floating->"星门已开启 · 轻点银绒把它抱起"
            else->r.line
        }
        val primary=r.panelAction
        if(story.talking||leg==Leg.CALL||primary!=null||leg==Leg.BEACON||atDoor){
            val options=if(story.talking)emptyList() else if(leg!=Leg.CALL)listOfNotNull(primary) else buildList{
                add("首航救援");if(voyage3d.ready)add("远征星图");add("蝶梦庭");add("逆雪原")
            }
            val label=when(story.current){
                "earthClimb"->"地球 · 穿云升空"
                "earthOrbit"->"近地轨道 · 静默屏障"
                "fracture","retrieve","cutoff"->"冰原坍塌 · 启用腕表星门"
                else->"首航 · 两个声音"
            }
            expeditionUi.value=story.epoch to Expedition.View(label,if(story.talking)story.line() else if(leg==Leg.CALL)"靠近中继站，或先去星港转转" else instruction,options)
            voyage3d.placePanel(eye,yaw,above=icy||leg==Leg.HOME||leg==Leg.DOCK||leg==Leg.ONLINE&&r.seconds<1.36f)
        }
        recenterFollowEntity?.apply {
            enabled=!story.talking&&leg!=Leg.CALL&&primary==null&&!atDoor&&leg!=Leg.BEACON&&!(atDoor&&meridian.action.busy)
            place(Vector3(eye.x-sin(yaw)*.87f,eye.y-(if(icy).49f else .31f),eye.z-cos(yaw)*.87f))
            rotEuler(-16f,yaw*57.29578f,0f)
            scaleTo(.68f)
        }
    }
    private fun rescuePodTarget():Vector3 {
        val v=stageRoot.convertPositionFrom(Vector3(.183f,.009f,-.2f),deskRoot)
        val a=stageYawDeg*.017453293f
        return Vector3(stageOrigin.x+v.x*cos(a)+v.z*sin(a),stageOrigin.y+v.y,stageOrigin.z-v.x*sin(a)+v.z*cos(a))
    }

    private val gateGesture=GateGesture()
    private val roomGate=RoomGateView()
    private var gateTrace=""
    private fun updateGate(allowed:Boolean,age:Long,dt:Float){
        val eye=latestHmdPos
        val gate=gateGesture
        val map=roomMeshScanner?.gateRoom
        if(!allowed || eye==null){
            meridian.menuPress=false;meridian.hide()
            if(gateTrace.isNotEmpty()){
                if(com.starcabin.spatial.BuildConfig.DEBUG)Log.i(TAG,"GATE_HIDDEN allowed=$allowed eye=${eye!=null}")
                gateTrace=""
            }
            gate.suspendInput()
            roomGate.root.enabled=false
            StarCabinStore.setGateHint("")
            return
        }
        fun sample(side:Int,p:Vector3?,amount:Float):GatePinch?{
            if(age !in 0L..89L || !amount.isFinite())return null
            val joints=handFrames.getOrNull(side)?:return null
            val tip=joints.getOrNull(10)?:return null
            val thumb=joints.getOrNull(5)?:return null
            fun ok(v:Vector3)=v.x.isFinite()&&v.y.isFinite()&&v.z.isFinite()&&abs(v.x)+abs(v.y)+abs(v.z)>.001f
            if(!ok(tip)||!ok(thumb))return null
            if(p!=null && ok(p))return GatePinch(V(p.x,p.y,p.z),amount)
            // Some frames have no pinch pose once fingers open. Require two real
            // fingertips visibly separated, never infer release from a missing pose.
            val a=V(tip.x,tip.y,tip.z);val b=V(thumb.x,thumb.y,thumb.z)
            if((a-b).length() !in .05f.. .18f)return null
            return GatePinch((a+b)*.5f,0f)
        }
        val pos=V(eye.x,eye.y,eye.z)
        meridian.tick(dt,handTimestamp,pos,latestHmdRot?:Quat(0f,0f,0f,1f),
            handFrames,age in 0L..89L,map,gate,gloves,stageYawDeg,::stagePoint,allowFloating=atDoor){
            haptic(40,113,20)
            CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
        }
        val held=gate.active
        val before=gate.fixed
        if(!layout.occupied&&!wristLatch&&!meridian.closeToCatch&&!meridian.action.busy&&!meridian.playing)gate.step(if(age in 0L..89L)handTimestamp else -2L,V(eye.x,eye.y,eye.z),
            sample(0,latestLeftPinchWorld,latestLeftPinchVal),sample(1,latestRightPinchWorld,latestRightPinchVal),map)
        if(!held&&gate.active)haptic(32,75,16)
        if(held&&!gate.active&&gate.fixed!=null&&gate.fixed!==before){
            haptic(54,108,24)
            Log.i(TAG,"GATE_RELEASE fixed")
        }
        val refreshing=map==null && roomMeshScanner?.refreshingGateMap==true
        val aperture=meridian.shown(gate.displayPose(android.os.SystemClock.elapsedRealtime(),refreshing))
        roomGate.show(aperture,gate.blocked,simTime,texBeamCore?:texStarGlow)
        if(com.starcabin.spatial.BuildConfig.DEBUG){
            val state="visible=${aperture!=null} map=${map!=null} recheck=${gate.waitingForScan} playing=${meridian.playing} lid=${meridian.action.unfolded} moving=${meridian.action.busy}"
            if(gateTrace!=state){Log.i(TAG,"GATE_RENDER $state");gateTrace=state}
        }
        StarCabinStore.setGateHint(when {
            refreshing && gate.waitingForScan -> "正在复核门前空间"
            map==null -> "星环 · 请授权并扫视地面和家具"
            gate.waitingForScan -> "正在复核门前空间 · 再按月牙扣收门"
            meridian.seeking -> "门前空间不足 · 合盖后朝空地再按"
            meridian.action.busy -> if(meridian.action.closing)"星门收拢中" else "正在接通欧罗巴"
            gate.active -> gate.hint
            gate.fixed!=null -> "捏环边调整 · 再按月牙扣收门"
            else -> "抬左腕 · 右手食指按金色月牙扣"
        })
    }

    private fun roomInput(st:com.starcabin.spatial.model.CabinState) {
        val home=st.mode==CabinMode.MR_DESK
        val eye=latestHmdPos
        val marker=if(handsLive)handFrames.getOrNull(0)?.getOrNull(1) else null
        val scanner=roomMeshScanner
        val living=bridge && wake.time>.15f
        val source=if(living)roomLightRoot.convertPositionFrom(Vector3(WakeSequence.X,0f,WakeSequence.Z),deskRoot) else marker
        scanner?.reflections=iblEntity
        scanner?.tickMainThread(home||living,st.roomSky||living,eye,
            if(living)stageYawDeg+desk.yawDegrees else stageYawDeg,source,
            tableReady && portalParts["planet"]!=null && tide?.occupied!=true,living,st.edisonLit)
    }

    private fun frameOfSky() {
        val t=roomMeshScanner?.strength?:0f
        portalParts["port"]?.apply {
            // Open the aperture outwards while preserving the desk and all hand targets.
            enabled=t<.99f
            scaleTo(1f-.98f*(t*t*(3f-2f*t)))
            place(Vector3(0f,.46f,-.87f))
        }
        portWeather?.update(transit.weather)
        portMoon?.apply {
            val m=transit.windowMoon
            place(Vector3(m.x,m.y,m.z));rotEuler(0f,m.yaw,0f)
        }
        portalParts["planet"]?.apply {
            enabled=true
            val k=.000994f+.00079f*t
            scaleVec(k,k,.00034f+t*.0005f)
            val drift=transit.roomPlanetOffset
            place(Vector3(.254f+.22f*t+drift,.509f+.21f*t+drift*.19f,-1.116f-.38f*t))
            rotEuler(0f,0f,drift*17f)
        }
    }

    private val handLayers=HandLayers()
    private var handsLive=false
    fun releaseFlightHands(){
        court.cancel();walker.stopDrag()
        gloves.forEach{it?.display(false)}
        handLayers.frame(false){setFlightHandLayer?.invoke(it)==true}
    }
    internal var setFlightHandLayer: ((Boolean) -> Boolean)? = null
    private fun drawGloves(dt:Float) {
        val st = StarCabinStore.state.value
        val inCabin = st.mode==CabinMode.SPACE_CRUISE && !st.exteriorView && !st.dockVolumeReady
        val frames=handFrames
        val stamp=handTimestamp
        val present=inCabin
        val active=present && handsLive
        var valid=0
        var tracked=0
        val visible=BooleanArray(2)
        for(side in 0..1) {
            val points=if(active)frames.getOrNull(side) else null
            val coords=points?.map { v -> v?.let { stagePoint(it) }?.let { V(it.x,it.y,it.z) } }
            val held=if(present)tide?.heldPiece(side) else null
            visible[side]=gloves[side]?.track(coords,stamp,held,tide?.mugFrame(side),dt,captureHands && present)==true
            if(visible[side] || points?.getOrNull(1)!=null)tracked++
            if(visible[side])valid++
        }
        // Preserve real hands in the room. On hardware only cover them after all
        // current poses were written successfully and the OS accepts the switch.
        val request = inCabin && valid>0 && tracked==valid && gloves.all { it!=null }
        if(!request)gloves.forEach{it?.display(false)}
        val render=if(captureHands)request else handLayers.frame(request){setFlightHandLayer?.invoke(it)==true}
        for(side in 0..1)gloves[side]?.display(visible[side] && render)
    }

    private suspend fun loadTrackedHands() {
        repeat(2) { side ->
            val path=if(side==0)"models/eva_glove_port.glb" else "models/eva_glove.glb"
            val rig=loadGlb(path,"Glove$side",stageRoot)?:return@repeat
            rig.enabled=false
            gloves[side]=runCatching { FlightWear(rig,side) }
                .onFailure { Log.e(TAG,"FLIGHT_SKIN_ERROR side=$side",it) }.getOrNull()
        }
    }
    private suspend fun streamSalvage() {
        deskRoot.addChild(crate)
        stageRoot.addChild(catchLight)
        (0..3).map(StarCabinStore::nextRelic).forEach { prize ->
            loadGlb(prize.assetPath,"Interact_Shelf",stageRoot)?.let {
                makeInteractable(it,.095f)
                it.enabled=false
                shelfPrizes[prize]=it
            }
        }
        makeInteractable(crate,.16f)
        for (key in listOf("case","lid","link0","link1","claw","wreck")) {
            val parent = when (key) {
                "case","lid" -> crate
                "wreck" -> stageRoot
                else -> mrDeskGroup
            }
            val id = if (key == "claw") "Interact_SalvageClaw" else "Ring_$key"
            loadGlb("models/ring_$key.glb", id, parent)?.also {
                it.enabled = false
                portalParts[key] = it
                if (key == "claw") makeInteractable(it,.08f)
            }
        }
        repeat(2) { i ->
            loadGlb("models/ring_veil.glb", "PhotonVeil$i", stageRoot, false)?.let {
                it.enabled = false
                strands.add(it)
            }
        }
    }

    fun beginTransfer(waypoint: Boolean = false) {
        val st = StarCabinStore.state.value
        if (st.mode != CabinMode.SPACE_CRUISE || StarCabinStore.busy) return
        if(!allCoreModelsLoaded){
            if(st.fix.landing?.parked==true)StarCabinStore.dockNotice("舱体还在加载，请稍后下船")
            return
        }
        if(waypoint && st.explorationMode==ExplorationMode.WRECK){
            if(!suit.docked&&st.fix.near==SectorId.SATURN_RINGS)suit.approach()
            return
        }
        if(st.explorationMode==ExplorationMode.IN_COCKPIT){
            if(transit.world.speed>.10||st.throttle>0f||transit.world.guided){
                FlightChart.order(Drive.BRAKE)
                return
            }
            if(st.fix.near==SectorId.BLACKHOLE_RUIN&&courtView==null){
                StarCabinStore.dockNotice("蝶梦庭正在连接，请稍后下船")
                scope.launch{ensureSectorAssetsLoaded(st.mode,SectorId.BLACKHOLE_RUIN)
                    StarCabinStore.dockNotice(if(courtView==null)"蝶梦庭模型未能加载" else "甲板就绪")}
                return
            }
            if(st.fix.near==SectorId.SKYDOME_HANGAR && hangarEnvModel==null){
                StarCabinStore.dockNotice("甲板未就绪，正在重新连接")
                scope.launch { ensureSectorAssetsLoaded(st.mode,SectorId.SKYDOME_HANGAR)
                    StarCabinStore.dockNotice(if(hangarEnvModel==null)"甲板加载失败，点下船重试" else "甲板就绪，可以下船")
                }
                return
            }
            if(st.fix.near==SectorId.EUROPA_CANYON && europaEnvModel==null)return
        }
        val a=transit.world.approach
        if(st.fix.near?.canDisembark==true&&a?.parked!=true)return
        outbound=st.explorationMode==ExplorationMode.IN_COCKPIT
        if(!outbound&&a?.site?.ruin==true&&(!walker.atHatch()||court.owner!=null))return
        if(!outbound&&a!=null&&!walker.atHatch()){
            StarCabinStore.setOnFootWaypoint(st.onFootWaypointIndex,"先走回舱门，或选择返回舷梯")
            walker.home()
            return
        }
        if(tide?.occupied==true){
            if(a?.parked==true){
                if(st.dockRequested)StarCabinStore.requestDockTable(false)
                StarCabinStore.dockNotice("先放下手里的物品，再选下船")
            }
            return
        }
        if(!phaseClock.begin())return
        if(st.dockRequested)StarCabinStore.requestDockTable(false)
        FlightChart.setJets()
        gangway=a?.parked==true
        court.cancel()
        if(gangway&&outbound){
            walker.boarding(requireNotNull(a),court)
            if(a.site.ruin)stageEye()?.let{walker.room(V(it.x,it.y,it.z),V(desk.center.x,desk.center.y,desk.center.z))}
        }
        suitCrossing=!gangway
        if(suitCrossing)suit.depart(st.explorationMode!=ExplorationMode.WRECK)
        phaseOwnsInput = true
        StarCabinStore.transmitting(true)
        CabinSoundEngine.play(CabinSfx.TRANSMIT)
        haptic(92,120,55)
        Log.i(TAG,"PHASE_START from=${st.explorationMode} waypoint=$waypoint")
    }

    fun tickPhase(dt: Float) {
        if (!phaseClock.running) return
        phaseClock.step(dt) {
            exteriorBlend = 0f
            onAirlockModeChanged(StarCabinStore.toggleAirlockDisembark())
            val arrived = StarCabinStore.state.value
            Log.i(TAG,"PHASE_SWAP ${arrived.explorationMode} point=${arrived.onFootWaypointIndex}")
            haptic(160,180,60)
        }
        val t = phaseClock.progress
        if(suitCrossing)suit.cross(t)
        if(gangway)walker.cross(t,outbound)
        val p = sin(PI.toFloat()*t).coerceAtLeast(0f)
        fun hand(input: Vector3?, side: Float): Vector3 {
            val q = input?.takeIf { handsLive }?.let { stagePoint(it) }
            if (q != null && q.y in .35f..2.2f && q.z < -.08f) return q
            return Vector3(.165f*side,1.37f,-.52f)
        }
        val left = hand(latestLeftPinchWorld,-1f)
        val right = hand(latestRightPinchWorld,1f)
        vfxKit.phase(phaseClock.running,left,right,t > .5f)
        strands.forEachIndexed { i, e ->
            val a = if (i == 0) left else right
            val side = if (i == 0) -1f else 1f
            e.enabled = phaseClock.running
            e.place(Vector3(a.x + -side*p*.084f, a.y + p*.072f, a.z))
            e.scaleVec(.04f+1.4f*p, .02f+.54f*p, .01f+1.18f*p)
            e.rotEuler(0f,side*86f*t,side*(-16f+12f*p))
        }
        if (!phaseClock.running) {
            suitCrossing=false;gangway=false
            phaseOwnsInput = false
            StarCabinStore.transmitting(false)
            Log.i(TAG,"PHASE_END ${StarCabinStore.state.value.explorationMode}")
        }
    }

    private fun logRecovery() {
        val st = StarCabinStore.state.value
        Log.i(TAG,"SALVAGE ${st.cargo} trips=${st.salvageTrips}")
    }

    fun salvage() {
        if (!allCoreModelsLoaded || StarCabinStore.busy) return
        if (StarCabinStore.state.value.explorationMode == ExplorationMode.WRECK) {
            if (StarCabinStore.openOnShelf()) {
                opening = lift * .31f
                latchStart = null
                logRecovery()
                CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
                haptic(120,155,55)
            }
            return
        }
        if (StarCabinStore.state.value.cargo == Cargo.OPEN) {
            val key = StarCabinStore.nextRelic(StarCabinStore.state.value.salvageTrips-1)
            anchorTrophyInRealHome(key)
        }
        if (StarCabinStore.beginHaul()) {
            haulSeconds = 0f
            CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
        } else if (StarCabinStore.openOrPack()) {
            logRecovery()
            opening = 0f
            relicEntities.forEach { (key, entity) ->
                entity.scaleTo(key.displayScale)
                if (key.surfaceKind == SurfaceKind.TABLE) {
                    entity.place(Vector3(key.deskX,key.deskY,key.deskZ))
                    entity.rotEuler(0f,key.defaultYaw,if(key == DeskRelic.TIME_CAPSULE) 88f else 0f)
                }
            }
            wristX = -.2f
            wristY = .54f
            CabinSoundEngine.play(CabinSfx.STAR_CATCH)
            syncVisibilityToState()
        }
    }

    // Only a live pinch close to the front latch can start a lift.
    private fun pollLatch() {
        val sinceSample=android.os.SystemClock.elapsedRealtime()-handTimestamp
        if (!handsLive) {
            // Keep the original grab through a single missed frame. Stale poses never raise the lid.
            if(sinceSample>490L) {lift=0f;latchStart=null}
            return
        }
        if (latchStart == null) latchSide = if (latestRightPinchVal >= latestLeftPinchVal) 1 else -1
        val value=if(latchSide==1) latestRightPinchVal else latestLeftPinchVal
        val p=(if(latchSide==1) latestRightPinchWorld else latestLeftPinchWorld)?.let { stagePoint(it) }
        if (p==null || value<.45f || abs(p.x-.08f)>.165f || abs(p.z+.54f)>.18f) {
            latchStart=null; lift=0f; return
        }
        if (latchStart==null && value>.72f && abs(p.y-1.412f)<.105f) {
            latchStart=p.y
            haptic(55,160,35)
            Log.i(TAG,"LATCH_GRIP side=$latchSide")
        }
        val start=latchStart ?: return
        lift=((p.y-start)/.074f).coerceIn(0f,1f)
        if (lift>=1f) {
            Log.i(TAG,"LATCH_LIFT side=$latchSide")
            salvage()
        }
    }

    private fun tickSalvage(dt: Float) {
        if (!allCoreModelsLoaded) return
        val st = StarCabinStore.state.value
        val home = st.mode == CabinMode.MR_DESK
        val away = st.explorationMode == ExplorationMode.WRECK && st.fix.near==SectorId.SATURN_RINGS
        val near = away && suit.docked && !suitCrossing
        val route=suit.offset
        val inHand = st.cargo == Cargo.FREE
        val show = (home && (!inHand || st.hauling)) || away
        val revealed = near && st.cargo == Cargo.OPEN
        val find = if (revealed) StarCabinStore.nextRelic(st.salvageTrips-1) else null
        shelfPrizes.forEach { (k,e) -> e.enabled = k == find }
        if (!near || revealed || st.transmitting) { latchStart=null; lift=0f }
        catchLight.enabled = near
        if (near) {
            catchLight.place(Vector3(.08f,1.52f,-.52f))
            caseLight.intensity = if (revealed) 12f+21f*exp(-opening*2f) else 9f
        }
        val panels = !waking && !st.transmitting && !st.detachedWindowsOpen && (!glassActive||toolsOpen)
        leftWindowEntity?.enabled = if(st.dockRequested) !st.transmitting && !st.dockPilotReady else panels
        rightWindowEntity?.enabled = panels && !away && !st.dockVolumeReady
        portalParts["wreck"]?.apply {
            enabled = away || (!home && st.exteriorView && st.fix.near == SectorId.SATURN_RINGS)
            if (selfEnabled) {
                place(when {
                    away -> Vector3(.31f+route.x,.845f+route.y,-.965f+route.z)
                    else -> Vector3(13f,-5.9f,-33f)
                })
                rotEuler(0f,if (away) 0f else -32f,0f)
            }
        }
        crate.enabled = show
        portalParts["case"]?.enabled = show
        portalParts["lid"]?.enabled = show
        if (!home && !away) return
        val haul = if (st.hauling) (haulSeconds/2.2f).coerceIn(0f,1f) else 0f
        fun smooth(v: Float): Float { val x = v.coerceIn(0f,1f); return x*x*(3f-2f*x) }
        
        val pickup = smooth((haul-.42f)/.58f)
        if (home) {
            frameOfSky()
            val extension = smooth(haul/.42f)
            val x = -.45f
            val y = .12f
            val tx = wristX + extension*(.11f-wristX) - pickup*.11f
            val ty = wristY + (.48f-wristY)*extension + .105f*sin(pickup*PI.toFloat())
            // Two 34 cm links. Upper elbow solution in the porthole's local XY plane.
            val dx = tx-x
            val dy = ty-y
            val half = sqrt(dx*dx+dy*dy).coerceAtMost(.6799f)*.5f
            val offset = kotlin.math.acos(half/.34f)
            val a = atan2(dy,dx)+offset
            val b = a-2f*offset
            val az = -.81f
            fun joint(key: String, px: Float, py: Float, rad: Float) {
                portalParts[key]?.apply {
                    enabled = inHand && st.hauling
                    place(Vector3(px,py,az))
                    rotEuler(0f,0f,rad*180f/PI.toFloat())
                }
            }
            joint("link0",x,y,a)
            joint("link1",x+.34f*cos(a),y+.34f*sin(a),b)
            joint("claw",tx,ty,0f)
            val drop = if (inHand) smooth((haul-.67f)/.33f) else 1f
            val holdX = if (haul < .42f) .11f else tx
            val holdY = if (haul < .42f) .48f else ty
            crate.place(Vector3(holdX*(1f-drop), (holdY-.235f)*(1f-drop)+.008f, az+(-.18f-az)*drop))
            crate.scaleTo(.76f+.24f*drop)
            orreryEntity?.enabled = inHand && !st.hauling
            val opened = st.cargo == Cargo.OPEN
            opening = if (opened) (opening+dt).coerceAtMost(2f) else 0f
            lidAngle = -108f*smooth(opening*1.65f)
            if (!inHand) {
                relicEntities.forEach { (key, value) ->
                    if (key.surfaceKind == SurfaceKind.TABLE) value.enabled = false
                }
            }
            if (opened) {
                val prize = StarCabinStore.nextRelic(st.salvageTrips-1)
                relicEntities[prize]?.apply {
                    enabled = true
                    val v = smooth((opening-.32f)*1.6f)
                    val sz = if (prize == DeskRelic.VOYAGER_PROBE) .19f else prize.displayScale
                    scaleTo(sz*(.01f+.99f*v))
                    val p = Vector3(0f,.108f+v*.125f,-.18f)
                    place(if (prize.surfaceKind == SurfaceKind.TABLE) p else stageRoot.convertPositionFrom(p,deskRoot))
                    rotEuler(0f,simTime*23f,0f)
                }
            }
        } else {
            val base = Vector3(.08f+route.x,1.244f+route.y,-.815f+route.z)
            crate.place(deskRoot.convertPositionFrom(base,stageRoot))
            crate.scaleTo(1f)
            if (near && !revealed && !StarCabinStore.busy) {
                pollLatch()
                if (StarCabinStore.state.value.cargo == Cargo.OPEN) return
            }
            if (revealed) {
                val before=opening
                opening=(opening+dt).coerceAtMost(3f)
                if (before<.47f && opening>=.47f) {
                    CabinSoundEngine.play(CabinSfx.STAR_CATCH)
                    haptic(65,170,50)
                }
            } else opening=0f
            lidAngle = if (revealed) -112f*smooth(opening/.58f) else -62f*lift
            if (find != null) shelfPrizes[find]?.apply {
                val v=smooth((opening-.22f)/.78f)
                val sz=if(find==DeskRelic.VOYAGER_PROBE) .17f else find.displayScale
                scaleTo(sz*(.001f+.999f*v))
                place(Vector3(base.x,base.y+.035f+.165f*v+.004f*sin(simTime*2f),base.z+.046f*v))
                rotEuler(0f,simTime*15f,0f)
            }
        }
        portalParts["lid"]?.apply {
            place(Vector3(0f,.109f,-.098f))
            rotEuler(lidAngle,0f,0f)
        }
        if (st.hauling) {
            haulSeconds += dt
            if (haul >= 1f) {
                StarCabinStore.finishHaul()
                logRecovery()
                CabinSoundEngine.play(CabinSfx.STAR_CATCH)
                haptic(130,185,80)
            }
        }
    }

    fun attachTo(
        content: SpatialViewContent,
        leftWindowPanel: Component,
        rightWindowPanel: Component,
        recenterPanel: Component,expeditionPanel:Component,
        glassPanels:List<Component>,glassWidth:Float,
    ) {
        voyage3d.panel.components.set(expeditionPanel)
        voyage3d.panelScale=.22f/glassWidth
        voyage3d.panel.scaleTo(voyage3d.panelScale)
        content.addEntity(voyage3d.surround);content.addEntity(voyage3d.world);content.addEntity(voyage3d.panel)
        content.addEntity(stageRoot)
        content.addEntity(roomLightRoot)
        content.addEntity(roomGate.root)
        content.addEntity(meridian.root)
        content.addEntity(rescueIce);content.addEntity(rescuePod)
        stageRoot.addChild(rescueSky)
        stageRoot.addChild(deskRoot)
        deskRoot.addChild(wakeRoot)
        wakeRoot.addChild(frameRoot("CabinWallWash").apply {place(Vector3(-.41f,1.17f,-.79f));components.set(cabinWash)})
        deskRoot.addChild(shipVesselRoot)
        shipVesselRoot.addChild(cockpitGroup)
        shipVesselRoot.addChild(mrDeskGroup)
        stageRoot.addChild(shipRoll);shipRoll.addChild(shipPitch);shipPitch.addChild(shipYaw);shipYaw.addChild(geoRoll);geoRoll.addChild(geoPitch)
        geoPitch.addChild(geoYaw);geoYaw.addChild(spaceGroup)
        spaceGroup.addChild(walkableWorldRoot)
        walkableWorldRoot.addChild(courtRoot)
        courtRoot.rotEuler(0f,Site.court.az.toFloat(),0f)
        walkableWorldRoot.addChild(pierRoot);pierRoot.addChild(hangarEnvGroup)
        hangarEnvGroup.place(Vector3(-3.4f,0f,0f));hangarEnvGroup.rotEuler(0f,180f,0f)
        walkableWorldRoot.addChild(iceAnchor);iceAnchor.addChild(iceGround);iceGround.addChild(europaEnvGroup)
        iceAnchor.rotEuler(0f,Site.camp.az.toFloat(),0f);iceGround.rotEuler(Site.camp.tilt.toFloat(),0f,0f)
        europaEnvGroup.place(Vector3(3.8f,0f,2.2f))
        stageRoot.addChild(homeMuseumRoot)

        recenterFollowEntity = Entity().apply {
            setName("RecenterFollowPill")
            components.set(TransformComponent().apply {
                setPosition(HIDDEN_POS)
                setScaleVector(Vector3(1.0f, 1.0f, 1.0f))
            })
            components.set(recenterPanel)
            enabled = false
        }.also { content.addEntity(it) }

        scope.launch {
            val probe=scope.launch{loadIblAsync()}
            loadVfxGlowTextures()
            buildLightingRig()
            val prefetched=if(concealed)scope.launch{
                probe.join()
                voyage3d.prefetchShell(scope,::loadGlb)
                voyage3d.prefetchHome(::loadGlb)
            }else null
            val opening=if(concealed)scope.launch {probe.join();loadOpening()} else null
            delay(16)
            buildSpatialWindows(leftWindowPanel, rightWindowPanel)
            glassPanels.forEachIndexed { i,component->
                val e=frameRoot("CabinGlass"+i)
                e.components.set(component)
                e.scaleTo(floatArrayOf(.30f,.30f,.30f,.227f,.312f)[i]/glassWidth)
                e.enabled=false;deskRoot.addChild(e);glass.add(e)
            }
            delay(16)
            buildHoloNavigationAndWarpVfx()
            buildRoomAdaptiveSafeDeckRing()
            vfxKit.init()
            delay(16)
            probe.join()
            opening?.join()
            streamCoreModelsAsync(prefetched)
            syncVisibilityToState()
            scope.launch {
                StarCabinStore.state
                    .map { it.mode to it.sector }
                    .distinctUntilChanged()
                    .collect { (m, sec) -> ensureSectorAssetsLoaded(m, sec) }
            }
            scope.launch {
                StarCabinStore.state
                    .map {
                        listOf(
                            it.mode,
                            it.explorationMode,
                            it.roomLayout,
                            it.exteriorView,
                            it.sector,
                            it.collectedRelics,
                            it.homePlacedRelics,
                            it.lanternLit,
                            it.edisonLit,
                            it.deskDetected,
                            it.lockedStation,
                            it.dysonRingsAligned,
                        )
                    }
                    .distinctUntilChanged()
                    .collect { syncVisibilityToState() }
            }
        }
    }

    private suspend fun loadVfxGlowTextures() {
        fun loadTex(path: String): TextureResource? = runCatching {
            TextureResource.load(path, LoadType.FROM_ASSETS)
        }.onFailure { Log.w(TAG, "VFX tex skip $path: ${it.message}") }.getOrNull()

        softLight = loadTex("textures/filament_psf.png")
        delay(16)
        contactMask = loadTex("textures/penumbra.png")
        delay(16)
        texStarGlow = loadTex("textures/vfx_star_glow.png")
        delay(16)
        texHoloRing = loadTex("textures/vfx_holo_ring.png")
        delay(16)
        texBeamCore = loadTex("textures/vfx_beam_core.png")
        delay(16)
    }

    private fun makeAdditiveMat(tex: TextureResource?, color: Color4): UnlitMaterial =
        UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(color)
            if (tex != null) setBaseColorTexture(tex)
            setDepthWrite(false)
            setApplyToneMapping(false)
        }

    private fun buildLightingRig() {
        // Key from the same upper-right hemisphere as the bright face of Saturn.
        val key = DirectionalLightComponent(Color4(1f,.944f,.861f,1f), 1670f, castsShadowEnabled = true).apply {
            shadowDepthBias = 0.0007f
            shadowFaceCullingMode = ShadowFaceCullingMode.BACK
        }
        sunKeyLight = key
        geoYaw.addChild(Entity().apply {
            setName("SaturnSunKey")
            components.set(TransformComponent().apply { setEulerAngles(EulerAngles(-27f, 128f, 0f)) })
            components.set(key)
        })

        // Subtle cool deep-space fill along dark terminator limb
        geoYaw.addChild(Entity().apply {
            setName("CosmicRimLight")
            components.set(TransformComponent().apply { setEulerAngles(EulerAngles(-14f, -57f, 0f)) })
            components.set(DirectionalLightComponent(Color4(.425f,.605f,1f,1f), 218f, castsShadowEnabled = false))
        })

        // Warm 2700K cozy cockpit lights
        val edison = PointLightComponent(Color4(1f,.694f,.441f,1f), 0f, 1.63f)
        edisonLight = edison
        shipVesselRoot.addChild(Entity().apply {
            setName("EdisonWarmPool")
            components.set(TransformComponent().apply { setPosition(Vector3(-.17f, .524f, -.337f)) })
            components.set(edison)
        })
        shipVesselRoot.addChild(Entity().apply {
            setName("PilotConsoleFill")
            components.set(TransformComponent().apply { setPosition(Vector3(-.382f, .578f, .018f)) })
            components.set(PointLightComponent(Color4(.617f,.762f,1f,1f), 27f, 1.13f))
        })
        shipVesselRoot.addChild(Entity().apply {
            setName("AftCabinWarmLamp")
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.54f, 1.55f)) })
            components.set(PointLightComponent(Color4(1f,.66f,.34f,1f), 78f, 2.2f))
        })
        shipVesselRoot.addChild(Entity().apply {
            setName("AftThrusterBounce")
            components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.08f, 6.35f)) })
            components.set(PointLightComponent(Color4(0.45f, 0.84f, 1.0f, 1f), 280f, 4.8f))
        })

        val gauge = PointLightComponent(Color4(1f,.692f,.396f,1f), 0f, .61f)
        gaugeLight=gauge
        cockpitGroup.addChild(Entity().apply {
            setName("OverheadGaugeWash")
            components.set(TransformComponent().apply { setPosition(Vector3(-.066f,.728f,-.128f)) })
            components.set(gauge)
        })
        // A faint moving patch of indirect light on the window posts and
        // leather when a sunlit ice face passes close to either side glass.
        val bounce=PointLightComponent(Color4(.52f,.756f,1f,1f),0f,1.34f)
        glacialLight=bounce
        cockpitGroup.addChild(Entity().apply {
            glacialSource=this;setName("ReflectedRingLight")
            components.set(TransformComponent());components.set(bounce)
        })
        val lantern = PointLightComponent(Color4(1f,.522f,.208f,1f), 0f, .81f)
        lanternLight = lantern
        shipVesselRoot.addChild(Entity().apply {
            lampCarrier=this; setName("LanternFlameLight")
            components.set(TransformComponent().apply { setPosition(Vector3(0.21f, 0.14f, -0.32f)) })
            components.set(lantern)
        })

        val jarGlow = PointLightComponent(Color4(0.22f, 0.88f, 1.0f, 1f), 36f, 0.90f)
        crystalJarLight = jarGlow
        shipVesselRoot.addChild(Entity().apply {
            jarCarrier=this; setName("CrystalJarAccent")
            components.set(TransformComponent().apply { setPosition(Vector3(-0.43f, 0.11f, -0.24f)) })
            components.set(jarGlow)
        })

        val hLight = PointLightComponent(Color4(1.0f, 0.86f, 0.64f, 1f), 1600f, 24f)
        hangarBayLight = hLight
        hangarEnvGroup.addChild(Entity().apply {
            setName("HangarOverheadFlood")
            components.set(TransformComponent().apply { setPosition(Vector3(0.8f, 7.2f, -2.8f)) })
            components.set(hLight)
        })

        // Europa-IX warm halogen floodlight + subtle geothermal turquoise fill
        val eLight = PointLightComponent(Color4(1.0f, 0.88f, 0.68f, 1f), 1450f, 28f)
        europaOutpostLight = eLight
        europaEnvGroup.addChild(Entity().apply {
            setName("EuropaOutpostFloodFill")
            components.set(TransformComponent().apply { setPosition(Vector3(-0.5f, 6.2f, -8.5f)) })
            components.set(eLight)
        })
        europaEnvGroup.addChild(Entity().apply {
            setName("EuropaFissureGlowLight")
            components.set(TransformComponent().apply { setPosition(Vector3(3.6f, 0.35f, -4.6f)) })
            components.set(PointLightComponent(Color4(0.22f, 0.92f, 1.0f, 1f), 360f, 8.5f))
        })
    }

    private fun buildHoloNavigationAndWarpVfx() {
        // Subtle Teleport Landing Ring & Beads (only shown for 1.2s during on-foot arc teleport!)
        val beadMesh = MeshResource.createBox(Vector3(0.08f, 0.08f, 0.002f))
        val beadMat = makeAdditiveMat(texStarGlow, Color4(0.45f, 0.96f, 0.90f, 0.88f))
        repeat(10) { idx ->
            val ent = ModelEntity(beadMesh, beadMat).apply {
                setName("TeleportBead_$idx")
                place(HIDDEN_POS)
            }
            stageRoot.addChild(ent)
            teleportBeadNodes += ent
        }
        teleportRingEntity = ModelEntity(
            MeshResource.createBox(Vector3(1.05f, 0.002f, 1.05f)),
            makeAdditiveMat(texHoloRing, Color4(0.40f, 0.96f, 0.90f, 0.90f)),
        ).apply {
            setName("TeleportHoloRing")
            place(HIDDEN_POS)
        }.also { stageRoot.addChild(it) }

        // Expanding Circular Sonar Pulse Wave across Europa snow
        sonarWaveRingEntity = ModelEntity(
            MeshResource.createBox(Vector3(1.0f, 0.002f, 1.0f)),
            makeAdditiveMat(texHoloRing, Color4(0.32f, 0.96f, 0.94f, 0.92f)),
        ).apply {
            setName("EuropaSonarHoloWave")
            place(HIDDEN_POS)
        }.also { stageRoot.addChild(it) }

        // Clean Hyper-Warp Light Tunnel (shown ONLY during the inter-sector passage!)
        val warpMesh = MeshResource.createBox(Vector3(0.055f, 0.002f, 6.0f))
        val warpCyan = makeAdditiveMat(texBeamCore, Color4(0.65f, 0.92f, 1.0f, 0.88f))
        val warpGold = makeAdditiveMat(texBeamCore, Color4(1.0f, 0.90f, 0.65f, 0.82f))
        repeat(28) { idx ->
            val ang = (idx.toFloat() / 28f) * PI.toFloat() * 2f
            val r = 2.6f + (idx % 4) * 0.85f
            val x = cos(ang) * r
            val y = 1.3f + sin(ang) * r * 0.72f
            val z = -4f - idx * 1.5f
            val ent = ModelEntity(warpMesh, if (idx % 4 == 0) warpGold else warpCyan).apply {
                setName("WarpStreak_$idx")
                place(HIDDEN_POS)
            }
            stageRoot.addChild(ent)
            warpTunnelNodes += WarpStreak(ent, x, y, z, 1.0f + (idx % 3) * 0.35f)
        }
    }

    private fun buildRoomAdaptiveSafeDeckRing() {
        roomSafeDeckRing = ModelEntity(
            MeshResource.createBox(Vector3(1.0f, 0.002f, 1.0f)),
            makeAdditiveMat(texHoloRing, Color4(0.38f, 0.92f, 0.86f, 0.42f)),
        ).apply {
            setName("RoomAdaptiveSafeDeckRing")
            place(Vector3(0f, 0.02f, -0.55f))
            scaleVec(2.4f, 1f, 2.0f)
        }.also { homeMuseumRoot.addChild(it) }
    }

    private val glass=mutableListOf<Entity>()
    private val layout=com.starcabin.spatial.model.DeckWindows()
    private val commands=java.util.concurrent.ConcurrentLinkedQueue<Int>()
    fun deckCommand(code:Int){if(code==9&&rescueDone&&voyage3d.ready)startJourney=true else commands.add(code)}
    private var visibleCards=0
    private var toolsOpen=false
    private var calibrated=false
    private var glassActive=false
    private var wristLatch=false
    private var wristGap=0f
    private var justDriving=false
    private fun deckFrame(available:Boolean,dt:Float):Boolean{
        if(glass.size!=5)return false
        val st=StarCabinStore.state.value
        val hmd=latestHmdPos
        glassActive=available&&hmd!=null
        if(!available||hmd==null){
            glass.forEach{it.enabled=false};layout.release();calibrated=false
            commands.clear();return false
        }
        fun local(v:Vector3):V=deskRoot.convertPositionFrom(v,null).let{V(it.x,it.y,it.z)}
        val eye=local(hmd)
        if(!calibrated){layout.arrange(eye);calibrated=true;visibleCards=0;toolsOpen=false}
        val driving=leftPinchGrabbingThrottle||rightPinchGrabbingStick||st.warpActive||st.fix.guided||st.throttle>.04f
        val wrist=handFrames.getOrNull(0)?.getOrNull(1)?.takeIf{handsLive}?.let(::local)
        val tip=handFrames.getOrNull(1)?.getOrNull(10)?.takeIf{handsLive}?.let(::local)
        val menu=wrist?.plus(V(.035f,.102f,.012f))
        val showWatch=menu!=null && wrist.y>eye.y-.29f && wrist.z<eye.z-.17f && (wrist-eye).length() in .23f.. .64f &&
            !driving&&!layout.occupied&&!usingWatch&&FlightChart.plan.value==null
        glass[3].enabled=showWatch
        wristGap=(wristGap-dt).coerceAtLeast(0f)
        if(showWatch){
            glass[3].place(Vector3(menu.x,menu.y,menu.z))
            val q=tip?.minus(menu)
            if(q==null||kotlin.math.abs(q.z)>.05f||kotlin.math.abs(q.y)>.048f)wristLatch=false
            if(q!=null&&kotlin.math.abs(q.x)<.083f&&kotlin.math.abs(q.y)<.029f&&kotlin.math.abs(q.z)<.025f&&!wristLatch){
                wristLatch=true;deckCommand(if(q.x<-.028f)0 else if(q.x>.028f)2 else 1)
            }
        }else wristLatch=false
        while(true){
            val code=commands.poll()?:break
            if(code in 0..2 && wristGap>0f)continue
            if(code in 0..2)wristGap=.34f
            when(code){
                0->{if(FlightChart.plan.value==null)FlightChart.show(st) else FlightChart.close()}
                1->{visibleCards=if(visibleCards==7)0 else 7;toolsOpen=false;FlightChart.close()}
                2->{if(meridian.aiming)meridian.menuPress=true else StarCabinStore.setGateHint(if(st.salvageTrips==0)"先取得星环腕表" else "翻转左腕，让表盘朝向自己")}
                3->{toolsOpen=!toolsOpen;visibleCards=0}
                in 4..6->visibleCards=visibleCards and (1 shl (code-4)).inv()
            }
        }
        val chart=FlightChart.plan.value!=null
        val pinch=listOf(latestLeftPinchWorld,latestRightPinchWorld).map{it?.takeIf{handsLive&&tide?.occupied!=true&&!gateGesture.active&&!meridian.playing}?.let(::local)}
        if(driving&&!justDriving){toolsOpen=false}
        justDriving=driving
        layout.step(pinch,floatArrayOf(latestLeftPinchVal,latestRightPinchVal),visibleCards!=0,chart,driving,visibleCards)
        if(driving)layout.clearLane()
        for(i in 0..2){
            val p=layout.places[i]
            glass[i].enabled=!chart&&visibleCards and (1 shl i)!=0
            glass[i].place(Vector3(p.x,p.y,p.z))
            glass[i].rotEuler(0f,atan2(layout.home.x-p.x,layout.home.z-p.z)*57.29578f,0f)
        }
        glass[4].enabled=true
        glass[4].place(Vector3(layout.home.x,(layout.home.y-.304f).coerceAtLeast(.105f),layout.home.z-.63f))
        glass[4].rotEuler(-23f,0f,0f)
        leftWindowEntity?.enabled=toolsOpen
        rightWindowEntity?.enabled=toolsOpen
        projection.zoom=layout.chartScale;projection.twist=layout.chartYaw
        projection.center=layout.home+V(0f,-.14f,-.84f)
        return layout.occupied||wristLatch
    }

    private fun buildSpatialWindows(leftPanel: Component, rightPanel: Component) {
        // ULTRA-CLOSE ERGONOMIC RETINA PANELS (100% unclipped across ALL modes — Cockpit, On-Foot & Home MR!)
        leftWindowEntity = Entity().apply {
            setName("LeftStarMapPanel")
            components.set(TransformComponent().apply {
                setPosition(Vector3(-.348f,.412f,-.013f))
                setEulerAngles(EulerAngles(-2f, 24f, 0f))
                setScaleVector(Vector3(0.273f, 0.273f, 0.273f))
            })
            components.set(leftPanel)
        }.also { deskRoot.addChild(it) }

        rightWindowEntity = Entity().apply {
            setName("RightRadioLogPanel")
            components.set(TransformComponent().apply {
                setPosition(Vector3(.348f,.412f,-.013f))
                setEulerAngles(EulerAngles(-2f, -24f, 0f))
                setScaleVector(Vector3(0.273f, 0.273f, 0.273f))
            })
            components.set(rightPanel)
        }.also { deskRoot.addChild(it) }
    }

    private suspend fun loadIblAsync() {
        val tex = withContext(Dispatchers.IO) {
            runCatching {
                val opt = ImageBasedLightingGenerationOption().apply {
                    name = "starcabin_flight_17"
                    sampleQuality = ImageBasedLightingSampleQuality.NORMAL
                }
                TextureResource.load("env/space_ibl.hdr", LoadType.FROM_ASSETS, opt)
            }.onFailure { Log.w(TAG, "IBL load skipped: ${it.message}") }.getOrNull()
        } ?: return
        val comp = ImageBasedLightComponent(ImageBasedLightSource.Single(tex), -.33f)
        Log.i(TAG, "CABIN_IBL_READY env/space_ibl.hdr")
        iblComp = comp
        iblEntity = Entity().apply {
            setName("StarCabinIBL")
            components.set(TransformComponent())
            components.set(comp)
        }.also { stageRoot.addChild(it) }
    }

    // Let the first reach finish before paging in the next large asset.
    // A hard deadline keeps an idle, closed hand from blocking launch indefinitely.
    private suspend fun yieldForHands(firstLook:Long=0L) {
        if(firstLook>0) delay(firstLook)
        val limit=android.os.SystemClock.elapsedRealtime()+4200L
        while(tide?.handling==true && android.os.SystemClock.elapsedRealtime()<limit) delay(80L)
    }

    private suspend fun loadGlb(assetPath: String, name: String, parent: Entity, attachIbl: Boolean = true): Entity? =
        loadSlots.withPermit {
            if(!concealed && tableReady && !allCoreModelsLoaded) {
                yieldForHands()
                val limit=android.os.SystemClock.elapsedRealtime()+4200L
                while(StarCabinStore.state.value.roomSky && (roomMeshScanner?.strength?:1f)<1f &&
                    android.os.SystemClock.elapsedRealtime()<limit)delay(66)
            }
            Log.i(TAG, "LOAD_START $assetPath ($name)")
            val ent = try {
                Entity.loadSuspend("asset://$assetPath")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "GLB load failed: $assetPath", t)
                null
            } ?: return@withPermit null
            ent.setName(name)
            val physical=attachIbl && !assetPath.endsWith("/ring_planet.glb")
            val casts=physical && (name in setOf("OriginalCabin","FlightShell","RoomVariants","ExplorationSites","ExpeditionKit","FieldShip","Voyage_saloon") ||
                assetPath.startsWith("models/console_") || assetPath.startsWith("models/prop_") ||
                assetPath.startsWith("models/collectible_") || name=="Interact_Seed" ||
                name.startsWith("Glove") || assetPath.endsWith("/ring_lid.glb"))
            var receivers=0
            var visited=0
            suspend fun lighting(node:Entity) {
                if(++visited%32==0)delay(1)
                // Multi-part GLBs (including the articulated fingers) have empty
                // transform parents. Only a mesh can receive a material reflection.
                if (node.components[com.pico.spatial.core.ecs.ModelComponent::class.java]!=null) {
                    if (physical) iblEntity?.let {node.components.set(ImageBasedLightReceiverComponent(it))}
                    node.components.set(DynamicShadowComponent(castsShadowEnabled=casts && node.getName()?.startsWith("CupLining")!=true,
                        receivesShadowEnabled=physical,shadowOnlyEnabled=false))
                    receivers++
                }
                for(child in node.getChildren())lighting(child)
            }
            lighting(ent)
            if(name in setOf("CockpitHullFrame","ConsoleLeftAvionics","ConsoleRightAvionics","Interact_FlightStick","Interact_Radio","Interact_Lantern"))panel.bind(ent)
            if (receivers==0) {
                if (physical) iblEntity?.let {ent.components.set(ImageBasedLightReceiverComponent(it))}
                ent.components.set(DynamicShadowComponent(castsShadowEnabled=casts,
                    receivesShadowEnabled=physical,shadowOnlyEnabled=false))
            }
            Log.i(TAG,"CABIN_LIGHT $name meshes=$receivers reflected=$physical casts=$casts")
            parent.addChild(ent)
            loadedModelCount++
            Log.i(TAG, "LOAD_DONE $assetPath count=$loadedModelCount")
            delay(20)
            ent
        }

    private fun destroyEntity(parent: Entity, ent: Entity?) {
        if (ent == null) return
        runCatching {
            parent.removeChild(ent)
            ent.destroy()
        }
    }

    private val panel=FlightPanel(::makeInteractable){ k ->
        if(k.radio)onRadioStationLocked(StarCabinStore.state.value.station)
        haptic(65,112,28)
    }
    private fun makeInteractable(ent: Entity, sphereRadius: Float) {
        ent.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(sphereRadius)),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        ent.components.set(InteractableComponent())
        ent.components.set(HoverEffectComponent())
    }

    /**
     * Streams ALWAYS-RESIDENT full-resolution 2K/1K cockpit + desk props + tabletop relics,
     * then immediately streams ONLY the active sector's 4K/2K heroes via `ensureSectorAssetsLoaded`.
     */
    private val previewOnEmulator get()=com.starcabin.spatial.BuildConfig.DEBUG && (captureHands ||
        android.os.Build.FINGERPRINT.contains("emulator",true) || android.os.Build.SUPPORTED_ABIS.any { it.startsWith("x86") })
    private var watchReady=false
    private suspend fun streamWatch() {
        if(!concealed)loadTrackedHands()
        vista=loadGlb("models/meridian_vista.glb","EuropaThroughGate",roomGate.root)
        loadGlb("models/meridian.glb","Meridian",meridian.root)?.let{
            val engraving=it.subpart("MeridianFrost")
            // Same sculpted ice and Jovian cloud deck in the instrument, at 59 mm diameter.
            // The far sheet stays above the dial and the near rim clears the closed lid.
            loadGlb("models/meridian_lens.glb","LensRelief",meridian.root,false)?.let { inset ->
                engraving?.enabled=false
                inset.scaleVec(.02955f,.02955f,.00104f)
                inset.rotEuler(0f,0f,31.8f)
                inset.place(Vector3(0f,0f,.01064f))
            }
            meridian.attach(it,context,previewOnEmulator)
            meridian.bindLatch { latch ->
                latch.setName("Interact_MoonLatch")
                makeInteractable(latch,.017f)
            }
        }
        watchReady=true
        Log.i(TAG,"WATCH_INPUT_READY models=$loadedModelCount")
    }

    private suspend fun streamCoreModelsAsync(prefetched:kotlinx.coroutines.Job?) {
        // Debug automation sends one visible action at a time to this APK only.
        if(com.starcabin.spatial.BuildConfig.DEBUG&&previewOnEmulator)scope.launch(Dispatchers.IO){
            val command=java.io.File(context.filesDir,"qa-v87")
            var last=""
            while(kotlinx.coroutines.currentCoroutineContext().isActive){
                delay(250)
                val (stamp,view)=expeditionUi.value
                val summary=view.title+" "+view.controls.joinToString("/")
                if(summary!=last||view.line.contains("前方 "))Log.i(TAG,"V87_PROMPT "+view.line)
                if(summary!=last){Log.i(TAG,"V87_ACTIONS "+summary);last=summary}
                if(!command.exists())continue
                val key=command.readText().trim()
                command.delete()
                withContext(Dispatchers.Main){
                    when{
                        key in view.controls -> expeditionAction(stamp,key)
                        key=="首航交互" && !story.talking && !voyage3d.active&&lastLeg!=null -> rescueTap()
                        else -> Log.w(TAG,"V87_UNAVAILABLE "+key)
                    }
                }
            }
        }
        if(concealed){
            val rescueStream=scope.launch {
                while(!voyage3d.deckReady&&!voyage3d.failed)delay(32)
                while(quickPort&&!voyage3d.ready&&!voyage3d.failed)delay(32)
                val watch=launch{streamWatch()}
                streamRescue(watch)
            }
            voyage3d.awaitFirstFlight={
                // Start rescue before unrelated destinations can occupy all GLB slots.
                while(!rescueReady&&!rescueDone&&!rescueStream.isCompleted&&!quickPort)delay(32)
            }
            voyage3d.bindTarget=::makeInteractable
            voyage3d.onDeckReady={
                voyage3d.lever?.let{makeInteractable(it,.15f)}
                voyage3d.dial?.let{makeInteractable(it,.135f)}
            }
            voyage3d.glintTexture=softLight
            voyage3d.load(::loadGlb,prefetched)
            if(voyage3d.failed&&!voyage3d.ready)quickPort=false
            rescueStream.join()
        }else streamWatch()
        // The star chart and the navigation core work as soon as the orrery is on the desk.
        orreryEntity = loadGlb("models/prop_solar_orrery.glb", "Interact_Orrery", shipVesselRoot)?.apply {
            place(Vector3(-.32f,0f,-.36f)); makeInteractable(this, .137f)
        }
        // Keep the foot bolted to the desk. The projected orbits turn at different speeds.
        fun movingParts(node:Entity) {
            val speed=when(node.getName()) {
                "Orbit_01"->22f; "Orbit_02"->15f; "Orbit_03"->10f; "Saturn"->8f; else->0f
            }
            if(speed!=0f) projectedRings+=node to speed
            node.getChildren().forEach(::movingParts)
        }
        orreryEntity?.let(::movingParts)
        if(concealed)orreryEntity?.enabled=false
        val instruments=TideScene(::stagePoint,shipVesselRoot,cockpitGroup,texStarGlow,contactMask,softLight,::makeInteractable) { big->
            if (big) { haptic(85,155,52);CabinSoundEngine.play(CabinSfx.STAR_CATCH) }
            else haptic(36,122,25)
        }
        tide=instruments
        loadGlb("models/tide_seed.glb","Interact_Seed",shipVesselRoot)?.let(instruments::addSeed)

        tableReady=true
        syncVisibilityToState()
        Log.i(TAG,"TIDE_INPUT_READY models=$loadedModelCount")
        if(!waking)yieldForHands(1250)
        // 2) Mixed-Reality Desk Trim + Persistent 1K Physical Props (ZERO 256/64 downsampling!)
        fallbackDeskSlab=loadGlb("models/cabin_writer.glb","MrFallbackDeskSlab",mrDeskGroup)?.apply {
            enabled=!StarCabinStore.state.value.deskDetected
        }
        loadGlb("models/mr_desk_trim.glb", "MrDeskTrim", mrDeskGroup)?.apply { place(Vector3(0f, 0.001f, 0f)) }
        radioEntity = loadGlb("models/prop_vintage_radio.glb", "Interact_Radio", shipVesselRoot)?.apply {
            place(Vector3(-.265f,0f,-.223f)); rotEuler(0f,16f,0f)
            // Keep the handle behind the faceplate so the keys win a ray hit.
            addChild(Entity().apply {
                setName("Interact_Radio");components.set(TransformComponent())
                place(Vector3(-.032f,.071f,.005f));makeInteractable(this,.039f)
            })
        }
        lanternEntity = loadGlb("models/prop_brass_lantern.glb", "Interact_Lantern", shipVesselRoot)?.apply {
            place(Vector3(.224f,0f,-.235f)); makeInteractable(this,.094f)
        }
        val mugKit=loadGlb("models/prop_camp_mug.glb", "PropCampMug", shipVesselRoot)

        instruments.bind(mugKit,lanternEntity,radioEntity,relicEntities)
        // Mount the coronas just inside the curved glass surfaces (canopy16.py).
        instruments.bulbs(listOf(
            Vector3(-0.604171f, 0.595066f, -0.087725f),
            Vector3(-0.567643f, 0.603919f, -0.359325f),
            Vector3(-0.520208f, 0.586889f, -0.483567f),
            Vector3(-0.444061f, 0.557112f, -0.643909f),
            Vector3(-0.390870f, 0.549567f, -0.806499f),
            Vector3(-0.282555f, 0.545652f, -0.869133f),
            Vector3(-0.095648f, 0.531186f, -0.867997f),
            Vector3(0.091008f, 0.531727f, -0.867983f),
            Vector3(0.277903f, 0.545222f, -0.869093f),
            Vector3(0.386257f, 0.552386f, -0.806446f),
            Vector3(0.439928f, 0.555629f, -0.643832f),
            Vector3(0.516177f, 0.586722f, -0.483466f),
            Vector3(0.563594f, 0.604995f, -0.359210f),
            Vector3(0.600047f, 0.593229f, -0.087626f)
        ))
        for(key in listOf("port","planet")){
            loadGlb("models/ring_$key.glb","Ring_$key",mrDeskGroup)?.let {
                portalParts[key]=it
                if(key=="port") {
                    portMoon=it.subpart("PortSatellite")
                    Log.i(TAG,"PORT_TRANSIT satellite="+(portMoon!=null))
                    it.place(Vector3(0f,.46f,-.87f))
                }
                else {
                    portWeather=it.bindWeather("desk")
                     frameOfSky()
                }
            }
        }
        syncVisibilityToState()
        Log.i(TAG,"TIDE_DESK_READY center=${desk.center} time=$simTime")
        // 1) V7 2K Cockpit Frame + Controls
        classicHull=loadGlb("models/cockpit_hull_frame.glb", "CockpitHullFrame", cockpitGroup)?.apply { place(Vector3(0f, 0f, 0f)) }
        leftConsoleEntity = loadGlb("models/console_left_avionics.glb", "ConsoleLeftAvionics", cockpitGroup)?.apply {
            place(Vector3(-0.416f, 0.0f, 0.122f))
        }
        throttleEntity = loadGlb("models/prop_throttle_lever.glb", "Interact_Throttle", shipVesselRoot)?.apply {
            place(Vector3(-0.465f, 0.019f, 0.184f))
            rotEuler(25f, 0f, 0f)
            makeInteractable(this, 0.15f)
        }
        rightConsoleEntity = loadGlb("models/console_right_avionics.glb", "ConsoleRightAvionics", cockpitGroup)?.apply {
            place(Vector3(0.416f, 0.0f, 0.122f))
        }
        flightStickEntity = loadGlb("models/prop_flight_stick.glb", "Interact_FlightStick", cockpitGroup)?.apply {
            place(Vector3(0.416f, 0.039f, 0.174f))
            addChild(Entity().apply {
                setName("Interact_FlightStick");components.set(TransformComponent())
                place(Vector3(0f,.078f,-.008f));makeInteractable(this,.056f)
            })
        }

        loadGlb("models/pilot_station.glb","PilotStation",cockpitGroup)?.let {
            classicSeat=it
            panel.fitInstruments(it,radioEntity)
        }
        loadGlb("models/nav_atlas.glb","NavigationAtlas",shipVesselRoot,false)?.let(projection::bind)
        // 3) Compact Tabletop Relics (Floor Voyager Probe & Wall Plaque load strictly in MR_DESK to maximize 2K/4K VRAM!)
        DeskRelic.entries.filter { it.surfaceKind == SurfaceKind.TABLE }.forEach { relic ->
            loadGlb(relic.assetPath, "Interact_Relic_${relic.name}", shipVesselRoot)?.let { ent ->
                ent.place(Vector3(relic.deskX, relic.deskY, relic.deskZ))
                if (relic == DeskRelic.TIME_CAPSULE) ent.rotEuler(0f, relic.defaultYaw, 88f) else ent.rotEuler(0f, relic.defaultYaw, 0f)
                ent.scaleTo(relic.displayScale)
                makeInteractable(ent, 0.13f)
                ent.enabled=false
                relicEntities[relic] = ent
            }
        }

        instruments.bindRelics(relicEntities)
        // 4) Load ONLY the initial active mode/sector's 4K/2K heroes right now!
        val st = StarCabinStore.state.value
        if(!waking || !wake.waiting)ensureSectorAssetsLoaded(st.mode, st.sector)

        streamSalvage()
        allCoreModelsLoaded = true
        if(rescueReady){
            rescueSky.enabled=false
            destroyEntity(rescueSky,rescuePlanet);destroyEntity(rescueSky,station)
            rescuePlanet=null;station=null
            Log.i(TAG,"CHAPTER_SKY_HANDOFF")
        }
        StarCabinStore.ready(true)
        syncVisibilityToState()
        Log.i(TAG, "StarCabin V62 ready models=$loadedModelCount")
    }

    /** Flight bodies share a single frame. Only walking interiors stream by proximity. */
    private suspend fun ensureSectorAssetsLoaded(mode: CabinMode, sector: SectorId) = sectorStreamMutex.withLock {
        fun unloadSky(){stellar.values.forEach{destroyEntity(spaceGroup,it)};stellar.clear()}
        fun unloadAftShip() { destroyEntity(cockpitGroup, shipAftEntity); shipAftEntity = null }
        if (mode == CabinMode.MR_DESK) {
            icePieces.clear()
            destroyEntity(spaceGroup, passageIce)
            passageIce = null
        }
        fun unloadSaturn() { deckWeather=null;destroyEntity(spaceGroup, saturnEntity); saturnEntity = null }
        fun unloadIcyMoon(){globe?.close();globe=null}
        fun unloadSkydomeExt() {
            stationRing=null;stationScope=null
            destroyEntity(spaceGroup,skydomeExteriorEntity);skydomeExteriorEntity=null
        }
        fun unloadBlackHole() {
            destroyEntity(spaceGroup, blackholeEntity); blackholeEntity = null
            destroyEntity(spaceGroup, lavaMoonEntity); lavaMoonEntity = null
        }
        fun unloadHangar() {
            destroyEntity(pierRoot,pierModel);pierModel=null
            destroyEntity(hangarEnvGroup, hangarEnvModel); hangarEnvModel = null
            destroyEntity(hangarEnvGroup, hangarCounterHolo); hangarCounterHolo = null
            destroyEntity(hangarEnvGroup, hangarCounterPlaque); hangarCounterPlaque = null
        }
        fun unloadEuropa() {
            frost.leave()
            frostView?.let{destroyEntity(shipYaw,it.root)}
            frostView=null
            destroyEntity(iceGround,padLights);padLights=null
            destroyEntity(europaEnvGroup, europaEnvModel); europaEnvModel = null
            destroyEntity(stageRoot, gravityExtractorEntity); gravityExtractorEntity = null
            europaNodes.forEach { n -> destroyEntity(europaEnvGroup, n.entity) }
            europaNodes.clear()
        }
        fun unloadHomeFloorWallTrophies() {
            listOf(DeskRelic.VOYAGER_PROBE, DeskRelic.STARCHART_PLAQUE).forEach { r ->
                relicEntities.remove(r)?.let { destroyEntity(homeMuseumRoot, it) }
            }
        }

        if (mode == CabinMode.MR_DESK) {
            court.cancel()
            courtView?.let{v->destroyEntity(courtRoot,v.model);lampCarrier?.let{destroyEntity(it,v.memory)}}
            courtView=null
            // Unload ALL heavy space & planetary worlds -> give 100% VRAM headroom to 2K Smithsonian Home MR Museum!
            unloadHangar(); unloadEuropa(); unloadBlackHole()
            unloadSaturn(); unloadIcyMoon(); unloadSkydomeExt()
            unloadSky(); unloadAftShip()

            listOf(DeskRelic.VOYAGER_PROBE, DeskRelic.STARCHART_PLAQUE).forEach { relic ->
                if (relic !in relicEntities) {
                    loadGlb(relic.assetPath, "Interact_Relic_${relic.name}", homeMuseumRoot)?.let { ent ->
                        ent.scaleTo(relic.displayScale)
                        makeInteractable(ent, 0.44f)
                        relicEntities[relic] = ent
                    }
                }
            }
            syncHomeMuseumAnchors()
            syncVisibilityToState()
            return@withLock
        }

        // SPACE_CRUISE: unload Home Floor/Wall trophies first, load the star populations and fuselage.
        unloadHomeFloorWallTrophies()
        for((id,_) in populations)if(id !in stellar){
            loadGlb("models/star_${id}.glb","Galaxy_${id}",spaceGroup,attachIbl=false)?.let{stellar[id]=it}
        }
        if (shipAftEntity == null) {
            shipAftEntity = loadGlb("models/ship_aft_fuselage.glb", "ShipAftFuselage", cockpitGroup)?.apply {
                place(Vector3(0f, 0f, 0f))
            }
        }

                if (saturnEntity == null) {
                    saturnEntity = loadGlb("models/space_saturn_cinema.glb", "SpaceSaturnCinema", spaceGroup, attachIbl = false)?.apply {
                        deckWeather=bindWeather("orbit")
                        enabled=false
                    }
                }
                if(globe==null)globe=GlacierView(spaceGroup)
                if (skydomeExteriorEntity == null) {
                    skydomeExteriorEntity = loadGlb("models/space_skydome_exterior.glb", "Interact_SkydomeExterior", spaceGroup)?.apply {
                        enabled=false
                        stationRing=subpart("Kepler")
                        stationScope=subpart("Zenith")
                        Log.i(TAG,"ORBIT_HUB ring="+(stationRing!=null)+" scope="+(stationScope!=null))
                        
                    }
                }
                if (passageIce == null) {
                    val belt = loadGlb("models/flight_ice.glb", "FlightIce", spaceGroup)
                    passageIce = belt
                    fun findRocks(e: Entity) {
                        val name = e.getName()
                        if (transit.streams.any { it.body.name==name }) {
                            icePieces[name] = e
                        }
                        e.getChildren().forEach(::findRocks)
                    }
                    belt?.let(::findRocks)
                    Log.i(TAG, "ORBIT_ICE nodes=" + icePieces.size)
                }
                if (blackholeEntity == null) {
                    blackholeEntity = loadGlb("models/space_blackhole_dyson.glb", "Interact_BlackHoleDyson", spaceGroup)?.apply {
                        enabled=false
                    }
                }
                if (lavaMoonEntity == null) {
                    lavaMoonEntity = loadGlb("models/space_lava_moon.glb", "SpaceLavaMoon", spaceGroup)?.apply {
                        enabled=false
                    }
                }
        // Place the open hangar and the ice patch before flight starts.
        // Arrival never loads another world or changes the cockpit transform.
        loadCourt()
        loadFrost()
        if(pierModel==null)pierModel=loadGlb("models/station_pier.glb","NorthPier",pierRoot)
        if(padLights==null)padLights=loadGlb("models/europa_lights.glb","PolarLights",iceGround)
        run {
                if (hangarEnvModel == null) {
                    hangarEnvModel = loadGlb("models/env_station_hangar.glb", "EnvStationHangar", hangarEnvGroup)?.apply {
                        place(Vector3(0f, 0f, 0f))
                    }
                }
                if (hangarCounterHolo == null) {
                    hangarCounterHolo = loadGlb("models/trophy_station_holo.glb", "Interact_HangarTrade_STATION_HOLO", hangarEnvGroup)?.apply {
                        place(Vector3(4.40f, 0.965f, -3.20f)); scaleTo(1.38f); makeInteractable(this, 0.40f)
                    }
                }
                if (hangarCounterPlaque == null) {
                    hangarCounterPlaque = loadGlb("models/trophy_starchart_plaque.glb", "Interact_HangarTrade_STARCHART_PLAQUE", hangarEnvGroup)?.apply {
                        place(Vector3(4.55f, 1.38f, -3.82f)); rotEuler(0f, -32f, 0f); scaleTo(1.15f); makeInteractable(this, 0.45f)
                    }
                }
        }
        run {
                if (europaEnvModel == null) {
                    europaEnvModel = loadGlb("models/env_europa_canyon.glb", "EnvEuropaCanyon", europaEnvGroup)?.apply {
                        place(Vector3(0f, 0f, 0f))
                    }
                }
                if (gravityExtractorEntity == null) {
                    gravityExtractorEntity = loadGlb("models/tool_gravity_extractor.glb", "GravityExtractorTool", stageRoot)?.apply {
                        place(HIDDEN_POS); scaleTo(1.08f)
                    }
                }
                if (europaNodes.isEmpty()) {
                    val pads = listOf(Vector3(2.45f, 0.0f, -3.14f), Vector3(6.8f, 0.0f, -6.25f))
                    pads.forEachIndexed { idx, p ->
                        loadGlb("models/trophy_aurora_cluster.glb", "Interact_EuropaNode_$idx", europaEnvGroup)?.let { ent ->
                            ent.place(p); ent.scaleTo(if (idx == 0) 2.25f else 1.85f); makeInteractable(ent, 0.72f)
                            europaNodes += EuropaExcavationNode(idx, ent, p)
                        }
                    }
                }
        }
        syncVisibilityToState()
    }

    private var previousLayout: ShipRoomLayout?=null
    fun applyRoomAdaptiveShipLayout(layout: ShipRoomLayout) {
        if(layout==previousLayout) return
        previousLayout=layout
        targetShipScaleX = layout.shipScaleX
        targetShipScaleZ = layout.shipScaleZ
        targetConsoleSpread = layout.consoleSpread
        roomSafeDeckRing?.scaleVec(layout.playW.coerceIn(1.4f, 3.8f), 1f, layout.playD.coerceIn(1.2f, 3.2f))
        Log.i(TAG, "Applied Room-Adaptive Ship Floorplan: ${layout.name} (scaleX=$targetShipScaleX scaleZ=$targetShipScaleZ spread=$targetConsoleSpread)")
    }

    fun beginLaunchSequence() {
        launchAnimProgress = 0.04f
        launchAnimating = true
        StarCabinStore.updateLaunchProgress(0.04f)
    }

    fun warpToSector(sec:SectorId){
        val st=StarCabinStore.state.value
        if(st.canPlot()) FlightChart.order(Drive.WARP,sec)
    }

    fun onAirlockModeChanged(expMode: ExplorationMode) {
        if(expMode==ExplorationMode.ON_FOOT_HANGAR||expMode==ExplorationMode.ON_FOOT_EUROPA){
            StarCabinStore.setOnFootWaypoint(0,"舷梯 · 左手捏住后拉行走")
        }else sonarPulseTimer=0f
        syncVisibilityToState()
    }

    fun teleportToNextWaypoint() {
        if(StarCabinStore.busy)return
        val st=StarCabinStore.state.value
        if(st.explorationMode==ExplorationMode.WRECK){beginTransfer(true);return}
        if(st.explorationMode==ExplorationMode.ON_FOOT_EUROPA&&frost.held)return
        if(st.explorationMode!=ExplorationMode.ON_FOOT_HANGAR&&st.explorationMode!=ExplorationMode.ON_FOOT_EUROPA)return
        val next=walker.toggleDestination()
        StarCabinStore.setOnFootWaypoint(if(next)1 else 0,if(!next)"步行返回舷梯" else if(walker.ice)"走向冰芯样本" else "走向交易台")
    }
    
    fun triggerEuropaSonar() {
        sonarPulseTimer = 2.6f
        StarCabinStore.triggerEuropaSonar()
        CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME, pitch = 0.85f)
        haptic(180, 140, 110)
    }

    fun triggerEuropaExtract(nodeIdx: Int = -1) {
        if(StarCabinStore.state.value.explorationMode!=ExplorationMode.ON_FOOT_EUROPA)return
        val chosen = europaNodes.filter{ !it.pulling && (nodeIdx<0 || nodeIdx==it.id) }
            .minByOrNull { kotlin.math.hypot(it.basePos.x-curWalkPos.x,it.basePos.z-curWalkPos.z) }
        if(chosen==null || abs(curWalkPos.y)>5f || kotlin.math.hypot(chosen.basePos.x-curWalkPos.x,chosen.basePos.z-curWalkPos.z)>1.72f){
            StarCabinStore.setOnFootWaypoint(1,"靠近水晶再采集")
            return
        }
        run {
            chosen.pulling = true
            chosen.pullProgress = 0f
            chosen.extracted = false
            extractActiveTimer = 1.45f
            extractSourceStagePos = Vector3(
                chosen.basePos.x - curWalkPos.x,
                chosen.basePos.y + 0.30f,
                chosen.basePos.z - curWalkPos.z,
            )
        }
        CabinSoundEngine.play(CabinSfx.STAR_CATCH, pitch = 1.12f)
        haptic(205, 195, 105)
    }

    fun triggerDysonResonancePulse() {
        if(transit.world.near!=SectorId.BLACKHOLE_RUIN)return
        dysonPulseTimer = 2.2f
        CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME)
    }

    fun anchorTrophyInRealHome(relic: DeskRelic) {
        val kit = homeMuseumKit ?: return
        val pose = kit.resolveSurface(relic.surfaceKind, desk)
        if (relic.surfaceKind == SurfaceKind.TABLE) {
            val worldPos = Vector3(pose.position.x + relic.deskX, pose.position.y + relic.deskY, pose.position.z + relic.deskZ)
            kit.saveTrophyAnchor(relic.name, SurfaceKind.TABLE, worldPos, relic.deskX, relic.deskY, relic.deskZ, relic.defaultYaw)
        } else {
            relicEntities[relic]?.apply {
                place(pose.position)
                rotEuler(0f, pose.yawDegrees, 0f)
            }
            kit.saveTrophyAnchor(relic.name, relic.surfaceKind, pose.position, 0f, 0f, 0f, pose.yawDegrees)
        }
        relicPopTimers[relic] = 0.45f
    }

    fun syncHomeMuseumAnchors() {
        val kit = homeMuseumKit
        val floorPose = kit?.resolveSurface(SurfaceKind.FLOOR, desk) ?: SpatialHomeMuseumKit.DEFAULT_FLOOR_EXHIBIT_SPOT
        val wallPose = kit?.resolveSurface(SurfaceKind.WALL, desk) ?: SpatialHomeMuseumKit.DEFAULT_WALL_PLAQUE_SPOT
        relicEntities[DeskRelic.VOYAGER_PROBE]?.apply {
            place(floorPose.position)
            rotEuler(0f, floorPose.yawDegrees, 0f)
        }
        relicEntities[DeskRelic.STARCHART_PLAQUE]?.apply {
            place(wallPose.position)
            rotEuler(0f, wallPose.yawDegrees, 0f)
        }
    }

    fun onRadioStationLocked(station: RadioStation) {
        when (station) {
            RadioStation.DEEP_SPACE_ARRAY -> {
                CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME)
                StarCabinStore.onDeepSpaceTelemetrySynced()
            }
            RadioStation.CAMPER_BEACON -> {
                CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
            }
            RadioStation.RAIN_FOCUS -> {
                if (StarCabinStore.state.value.fix.near == SectorId.BLACKHOLE_RUIN) {
                    triggerDysonResonancePulse()
                }
            }
            RadioStation.LOFI_RING -> Unit
        }
    }

    fun syncVisibilityToState() {
        val st = StarCabinStore.state.value
        val inSpace = st.mode == CabinMode.SPACE_CRUISE
        val onFootHangar = inSpace && st.explorationMode == ExplorationMode.ON_FOOT_HANGAR
        val onFootEuropa = inSpace && st.explorationMode == ExplorationMode.ON_FOOT_EUROPA
        val onWreck = inSpace && st.explorationMode == ExplorationMode.WRECK
        val onCourt=inSpace&&st.explorationMode==ExplorationMode.ON_FOOT_COURT
        val isOnFoot = onFootHangar || onFootEuropa || onWreck || onCourt
        val showHangarEnv = onFootHangar
        val showEuropaEnv = onFootEuropa
        val inBlackHole = inSpace && !showHangarEnv && !showEuropaEnv && st.fix.near == SectorId.BLACKHOLE_RUIN
        val openOrbit = inSpace

        relicEntities.forEach { (key, e) ->
            if (st.cargo != Cargo.OPEN || inSpace) {
                e.scaleTo(key.displayScale)
                if (key.surfaceKind == SurfaceKind.TABLE) e.place(Vector3(key.deskX,key.deskY,key.deskZ))
            }
        }
        orreryEntity?.enabled = inSpace || st.cargo == Cargo.FREE
        cockpitGroup.enabled = inSpace
        spaceGroup.enabled = inSpace
        mrDeskGroup.enabled = !inSpace
        fallbackDeskSlab?.enabled = !inSpace && !st.deskDetected
        walkableWorldRoot.enabled = inSpace
        hangarEnvGroup.enabled = inSpace
        europaEnvGroup.enabled = inSpace
        homeMuseumRoot.enabled = !inSpace
        gravityExtractorEntity?.enabled = onFootEuropa && extractActiveTimer>0f

        saturnEntity?.enabled = openOrbit
        lavaMoonEntity?.enabled = openOrbit
        skydomeExteriorEntity?.enabled = openOrbit
        blackholeEntity?.enabled = openOrbit

        throttleEntity?.place(
            if (inSpace) Vector3(-0.465f * curConsoleSpread, 0.019f, 0.184f) else Vector3(-0.41f, 0.016f, -0.04f),
        )

        val cruising = inSpace && !isOnFoot && !st.exteriorView
        passageIce?.enabled = cruising || onWreck
        val panelX = if (cruising) .356f else .348f
        val panelY = if (cruising) .339f else .412f
        leftWindowEntity?.place(Vector3(-panelX,panelY,-.013f))
        leftWindowEntity?.rotEuler(-2f, 24f, 0f)
        leftWindowEntity?.scaleTo(.283f)
        rightWindowEntity?.place(Vector3(panelX,panelY,-.013f))
        rightWindowEntity?.rotEuler(-2f, -24f, 0f)
        rightWindowEntity?.scaleTo(.283f)

        DeskRelic.entries.forEach { relic ->
            val owned = relic in st.collectedRelics
            val placedHome = relic in st.homePlacedRelics
            val visible = if (!inSpace) (owned && placedHome) else (owned && relic.surfaceKind == SurfaceKind.TABLE)
            relicEntities[relic]?.enabled = visible
        }
        if (!inSpace) syncHomeMuseumAnchors()

        // Sync PICO OS 6 Native GPU Particle & Cinema SpotLight Rig!
        val voyagerHomePos = if (!inSpace && DeskRelic.VOYAGER_PROBE in st.homePlacedRelics && DeskRelic.VOYAGER_PROBE in st.collectedRelics) {
            (homeMuseumKit?.resolveSurface(SurfaceKind.FLOOR, desk) ?: SpatialHomeMuseumKit.DEFAULT_FLOOR_EXHIBIT_SPOT).position
        } else null
        vfxKit.syncState(
            inSpace = inSpace,
            inBlackHole = inBlackHole,
            showHangarEnv = showHangarEnv,
            showEuropaEnv = showEuropaEnv,
            inCockpit = !isOnFoot && !st.exteriorView,
            voyagerPos = voyagerHomePos,
        )

        hangarBayLight?.intensity = if (showHangarEnv) 1600f else 0f
        europaOutpostLight?.intensity = if (showEuropaEnv) 1450f else 0f
        crystalJarLight?.intensity = if (relicEntities[DeskRelic.STAR_CRYSTAL_JAR]?.selfEnabled==true) 6.5f else 0f
        lightMode=-1
        lightAtDesk(st)
    }

    private fun lightAtDesk(st:com.starcabin.spatial.model.CabinState) {
        val home=st.mode==CabinMode.MR_DESK
        val near=home || (st.explorationMode==ExplorationMode.IN_COCKPIT && !st.exteriorView)
        val mode=when {
            home -> 0
            !near -> 2
            else -> 1
        }
        val step=if(home) ((roomMeshScanner?.strength?:0f)*80f).toInt().coerceIn(0,80) else 0
        // Sample the same smooth reveal as the wall mesh. Avoid redundant
        // component writes while the room and the viewer are at rest.
        if(mode!=lightMode || step!=lightStep || lastBulbState!=st.edisonLit) {
            lastBulbState=st.edisonLit
            lightStep=step
            lightMode=mode
            val night=step/80f
            sunKeyLight?.intensity=when {
                home -> 1400f-1190f*night
                st.sector==SectorId.BLACKHOLE_RUIN -> 980f
                st.sector==SectorId.SKYDOME_HANGAR -> 1320f
                st.sector==SectorId.EUROPA_CANYON -> 1770f
                near -> 738f
                else -> 2340f
            }
            edisonLight?.intensity=when {
                home -> 23f-20f*night
                st.edisonLit -> 138f
                else -> 0f
            }
            gaugeLight?.intensity=if (!home && st.edisonLit) 5.5f else 0f
            iblComp?.intensityExponent=when {
                home -> -.44f-1.69f*night
                near -> -.966f
                else -> -.36f
            }
        }
        lanternLight?.intensity=if (st.lanternLit && lanternEntity?.selfEnabled==true)
            (if(bridge)93f else if(near && !home)83f else 52f)+.52f*sin(simTime*2.3f)+.37f*cos(simTime*1.1f) else 0f
    }

    fun stageEye():Vector3?=latestHmdPos?.let { stageRoot.convertPositionFrom(it,null) }

    fun placeDesk(surface: DeskSurface) {
        deskResolved=true
        desk = surface
        deskRoot.place(surface.center)
        deskRoot.rotEuler(0f, surface.yawDegrees, 0f)
        StarCabinStore.setDeskDetected(surface.detected,surface.fitNote)
        roomMeshScanner?.fitGlass(surface.frameX,surface.frameY)
        if(concealed && wake.finished)animateShell()
        syncHomeMuseumAnchors()
        syncVisibilityToState()
    }

    fun updateHmdPose(pos: Vector3, rot: Quat) {
        latestHmdPos = pos
        latestHmdRot = rot
    }

    private val handTimestamp get()=hands.time
    private var handSampleLog = 0L
    fun updateBareHandsWorkerSafe(
        data:com.pico.spatial.tracking.hand.HandTrackingData,
        leftPinchPos: Vector3?,
        leftPinchVal: Float,
        rightPinchPos: Vector3?,
        rightPinchVal: Float,
        rightAimPos: Vector3?,
    ) {
        fun copy(v:Vector3?)=v?.let { Vector3(it.x,it.y,it.z) }
        val sampledAt=android.os.SystemClock.elapsedRealtime()
        val frames=listOf(data.left,data.right).map { hand ->
            val joints=MutableList<Vector3?>(26){null}
            hand?.handJoints?.forEach { j ->
                if(j.index.ordinal in joints.indices)joints[j.index.ordinal]=copy(j.position)
            }
            joints
        }
        val duplicate=GloveContact.duplicate(frames[0],frames[1]) { a,b ->
            val x=a.x-b.x; val y=a.y-b.y; val z=a.z-b.z
            sqrt(x*x+y*y+z*z)
        }
        val dropLeft=duplicate && leftPinchVal<=rightPinchVal
        val dropRight=duplicate && !dropLeft
        if(duplicate)frames[if(dropLeft)0 else 1].fill(null)
        pendingHands=HandSample(sampledAt,frames,
            if(dropLeft)null else copy(leftPinchPos),if(dropLeft)0f else leftPinchVal,
            if(dropRight)null else copy(rightPinchPos),if(dropRight)0f else rightPinchVal,
            if(dropRight)null else copy(rightAimPos))
        if(captureHands && sampledAt-handSampleLog>650L && (rightPinchVal>.7f || leftPinchVal>.7f)){
            handSampleLog=sampledAt
            Log.i(TAG,"HAND_SAMPLE left=$leftPinchPos right=$rightPinchPos values=$leftPinchVal/$rightPinchVal")
        }
    }

    fun recenterToHmd(reason: String): Boolean {
        val pos = latestHmdPos ?: return false
        val rot = latestHmdRot ?: Quat(0f, 0f, 0f, 1f)
        val fwdX = -(2f * (rot.x * rot.z + rot.w * rot.y))
        val fwdZ = -(1f - 2f * (rot.x * rot.x + rot.y * rot.y))
        val horizLen = sqrt(fwdX * fwdX + fwdZ * fwdZ)
        val yawDeg = if (horizLen > 0.05f) {
            Math.toDegrees(atan2((-fwdX / horizLen).toDouble(), (-fwdZ / horizLen).toDouble())).toFloat()
        } else 0f

        stageOrigin = Vector3(pos.x, (pos.y - 1.50f).coerceIn(-0.45f, 0.45f), pos.z)
        voyage3d.resetAnchor()
        stageYawDeg = yawDeg
        stageRoot.place(if(voyage3d.active)HIDDEN_POS else stageOrigin)
        stageRoot.rotEuler(0f, stageYawDeg, 0f)
        recenterFollowEntity?.enabled = false
        offAxisSec = 0f
        deskAnchor?.recalibrate()
        Log.i(TAG, "Recentered cabin to HMD ($reason): origin=$stageOrigin yaw=$stageYawDeg")
        return true
    }

    fun triggerTractorBeam(targetId: Int = -1) {
        val exp = StarCabinStore.state.value.explorationMode
        if (exp == ExplorationMode.ON_FOOT_EUROPA) {
            triggerEuropaExtract(targetId)
            return
        }
        val unlocked = StarCabinStore.onCrystalCaptured()
        if (unlocked != null) {
            relicPopTimers[unlocked] = 0.45f
            anchorTrophyInRealHome(unlocked)
        }
        CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME)
        haptic(180, 190, 95)
    }

    fun onEntityTapped(entityName: String) {
        if(entityName=="Interact_WarmSilver"){
            if(voyage3d.active && story.port==Expedition.Port.REST && !story.preview && !story.talking)
                expeditionAction(story.epoch,"捧起银绒")
            return
        }
        if(!voyage3d.active&&entityName=="Interact_FieldDial"&&wake.finished&&!rescueDone){
            if(!ascent.orbit)startClimb() else if(first.leg==Leg.CALL||first.panelAction!=null)rescueTap()
            return
        }
        if(voyage3d.active&&entityName in setOf("Interact_FieldDial","Interact_Climb")){
            val keys=story.view().controls
            val target=if(entityName=="Interact_FieldDial")listOf("悬停","着陆","星图") else listOf("制动","推进","升高","升空")
            target.firstOrNull{it in keys}?.let{expeditionAction(story.epoch,it)}
            return
        }
        if(entityName=="Interact_Climb"){startClimb();return}
        if(waking){
            if(entityName=="Interact_Awake")wake.tap()
            return
        }
        if(rescueReady&&!rescueDone){
            if(entityName=="Interact_MoonLatch"&&atDoor&&meridian.floating&&!story.talking&&meridian.aiming){
                meridian.menuPress=true
                return
            }
            if(first.leg==Leg.DOOR){
                if(entityName=="Interact_Rescue"&&meridian.floating&&meridian.action.unfolded&&!meridian.action.busy)rescueTap()
                return
            }
            if(entityName=="Interact_Lander"||entityName=="Interact_Rescue"||entityName=="Interact_Orrery")rescueTap()
            return
        }
        if (StarCabinStore.busy) return
        Log.i(TAG, "Entity tapped: $entityName")
        if(handsLive && entityName.startsWith("Interact_Deck_"))return
        if(entityName.startsWith("Interact_ChartStop")){
            if(!handsLive)entityName.removePrefix("Interact_ChartStop").toIntOrNull()?.let {
                SectorId.entries.getOrNull(it)?.let(FlightChart::preview)
            }
            return
        }
        if(panel.tap(entityName))return
        if(tide?.tap(entityName)==true) return
        if (StarCabinStore.state.value.detachedWindowsOpen && entityName.contains("Radio")) {
            com.starcabin.spatial.StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke()
            return
        }
        if (entityName.contains("Salvage")) {
            val st = StarCabinStore.state.value
            if (st.explorationMode == ExplorationMode.WRECK && st.onFootWaypointIndex == 0) beginTransfer(true)
            else salvage()
            return
        }
        if (StarCabinStore.state.value.explorationMode == ExplorationMode.WRECK) return
        when {
            entityName.contains("Throttle", ignoreCase = true) -> {
                onLaunchRequested?.invoke() ?: run {
                    CabinSoundEngine.play(CabinSfx.SWITCH_FLIP)
                    StarCabinStore.toggleLaunch()
                }
            }
            entityName.contains("Radio", ignoreCase = true) -> {
                CabinSoundEngine.play(CabinSfx.RADIO_CLICK)
                val st = StarCabinStore.cycleStation(1)
                onRadioStationLocked(st)
                haptic(120, 210, 45)
            }
            entityName.contains("Lantern", ignoreCase = true) -> {
                CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                StarCabinStore.toggleLantern()
                haptic(110, 160, 40)
            }
            entityName.contains("Orrery", ignoreCase = true) -> {
                val s=StarCabinStore.state.value
                if(s.mode==CabinMode.MR_DESK)StarCabinStore.toggleRoomSky()
                else if(FlightChart.plan.value!=null)FlightChart.close() else FlightChart.show(s)
            }
            entityName.contains("SkydomeExterior", ignoreCase = true) -> {
                FlightChart.order(Drive.PIN,SectorId.SKYDOME_HANGAR)
            }
            entityName.contains("BlackHoleDyson", ignoreCase = true) -> {
                triggerDysonResonancePulse()
            }
            entityName.contains("FlightStick", ignoreCase = true) -> {
                CabinSoundEngine.play(CabinSfx.PROP_TACTILE)
                val nextSteer = if (StarCabinStore.state.value.steerX >= 0f) -0.55f else 0.55f
                StarCabinStore.setSteer(nextSteer, 0f)
                haptic(140, 180, 50)
            }
            entityName.contains("HangarTrade_", ignoreCase = true) -> {
                if(StarCabinStore.state.value.explorationMode!=ExplorationMode.ON_FOOT_HANGAR ||
                    kotlin.math.hypot(4.4f-curWalkPos.x,-3.2f-curWalkPos.z)>2.0f)return
                val key = entityName.substringAfter("HangarTrade_")
                DeskRelic.entries.firstOrNull { it.name == key }?.let { relic ->
                    val ok = StarCabinStore.tradeOrClaimTrophy(relic)
                    CabinSoundEngine.play(if (ok) CabinSfx.SIGNAL_CHIME else CabinSfx.RADIO_CLICK)
                    if (ok) anchorTrophyInRealHome(relic)
                    haptic(195, 210, 90)
                }
            }
            entityName.contains("EuropaNode_", ignoreCase = true) -> {
                val id = entityName.substringAfterLast('_').toIntOrNull() ?: -1
                triggerEuropaExtract(id)
            }
            entityName.contains("Relic_", ignoreCase = true) -> {
                val key = entityName.substringAfter("Relic_")
                DeskRelic.entries.firstOrNull { it.name == key }?.let { relic ->
                    CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME)
                    StarCabinStore.inspectRelic(relic)
                    relicPopTimers[relic] = 0.45f
                    haptic(130, 200, 55)
                }
            }
        }
    }

    fun onEntityDragged(entityName: String, dx: Float, dy: Float, dz: Float=0f) {
        if(waking)return
        if(handsLive && entityName.startsWith("Interact_Deck_"))return
        if(!StarCabinStore.busy && panel.drag(entityName,dx,dy))return
        if (!StarCabinStore.busy && tide?.drag(entityName,dx,dy,dz)==true) return
        if (StarCabinStore.busy || StarCabinStore.state.value.explorationMode == ExplorationMode.WRECK) return
        if (entityName.contains("SalvageClaw")) {
            wristX = (wristX+dx).coerceIn(-.36f,.13f)
            wristY = (wristY+dy).coerceIn(.31f,.66f)
            val r = kotlin.math.hypot(wristX+.45f,wristY-.12f)
            if (r > .679f) {
                wristX = -.45f+(wristX+.45f)*.679f/r
                wristY = .12f+(wristY-.12f)*.679f/r
            }
            if (kotlin.math.hypot(wristX-.11f,wristY-.48f)<.065f) salvage()
            return
        }
        when {
            entityName.contains("Throttle", ignoreCase = true) -> {
                val prevMode = StarCabinStore.state.value.mode
                val cur = StarCabinStore.state.value.throttle
                StarCabinStore.setThrottle((cur + dy * 2.2f).coerceIn(0f, 1f))
                val nextMode = StarCabinStore.state.value.mode
                if (prevMode == CabinMode.MR_DESK && nextMode == CabinMode.SPACE_CRUISE) {
                    CabinSoundEngine.play(CabinSfx.WARP_JUMP)
                    beginLaunchSequence()
                }
            }
            entityName.contains("FlightStick", ignoreCase = true) -> StarCabinStore.nudgeSteer(dx * 2.8f, dy * 2.2f)
            entityName.contains("Radio", ignoreCase = true) -> {
                val deltaMhz = dx * 18.0f
                if (abs(deltaMhz) >= 0.15f) {
                    StarCabinStore.nudgeFrequency(deltaMhz)?.let { locked ->
                        onRadioStationLocked(locked)
                        haptic(120, 210, 45)
                    }
                }
            }
        }
    }

    private fun processBareHandPinchMainThread(inSpace: Boolean) {
        val leftVal = if(panel.held(0))0f else latestLeftPinchVal
        val rightVal = if(panel.held(1))0f else latestRightPinchVal
        val leftWorld = latestLeftPinchWorld
        val rightWorld = latestRightPinchWorld

        if (leftWorld != null && leftVal > 0.72f) {
            val local = runCatching { deskRoot.convertPositionFrom(leftWorld, null) }.getOrNull()
            if (local != null) {
                val tx = if (inSpace) -0.465f * curConsoleSpread else -0.41f
                val tz = if (inSpace) 0.184f else -0.04f
                val dist = sqrt((local.x - tx) * (local.x - tx) + (local.y - 0.10f) * (local.y - 0.10f) + (local.z - tz) * (local.z - tz))
                if (!leftPinchGrabbingThrottle && dist < .136f) {
                    leftPinchGrabbingThrottle = true
                    leftPinchThrottleAnchorZ = local.z
                    leftPinchThrottleBase = StarCabinStore.state.value.throttle
                    StarCabinStore.setHandPinchStatus("左手捏合操控推杆")
                }
                if (leftPinchGrabbingThrottle) {
                    StarCabinStore.setThrottle((leftPinchThrottleBase + (leftPinchThrottleAnchorZ - local.z) * 4.2f).coerceIn(0f, 1f))
                }
            }
        } else if (leftPinchGrabbingThrottle) {
            leftPinchGrabbingThrottle = false
            StarCabinStore.setHandPinchStatus("射线 / 裸手捏合就绪")
        }

        if (rightWorld != null && rightVal > 0.72f) {
            val local = runCatching { deskRoot.convertPositionFrom(rightWorld, null) }.getOrNull()
            if (local != null) {
                val sx0 = 0.416f * curConsoleSpread
                val stickDist = sqrt((local.x - sx0) * (local.x - sx0) + (local.y - 0.14f) * (local.y - 0.14f) + (local.z - 0.174f) * (local.z - 0.174f))
                if (inSpace && !rightPinchGrabbingStick && stickDist < .127f) {
                    rightPinchGrabbingStick = true
                    rightPinchStickAnchorX = local.x
                    rightPinchStickAnchorY = local.y
                    StarCabinStore.setHandPinchStatus("右手捏合驾驶摇杆")
                }
                if (rightPinchGrabbingStick) {
                    StarCabinStore.setSteer(((local.x - rightPinchStickAnchorX) * 6.5f).coerceIn(-1f, 1f), ((local.y - rightPinchStickAnchorY) * 6.0f).coerceIn(-1f, 1f))
                }
            }
        } else if (rightPinchGrabbingStick) {
            rightPinchGrabbingStick = false
            StarCabinStore.setHandPinchStatus("射线 / 裸手捏合就绪")
        }
    }

    fun tick(dt: Float,elapsed:Float) {
        if(CabinSoundEngine.suspended)return
        hands=pendingHands
        val sampleAge=android.os.SystemClock.elapsedRealtime()-handTimestamp
        handsLive=sampleAge>=0L && sampleAge<(if(captureHands)285L else 90L)
        simTime += dt
        if(journeyTick(elapsed))return
        if (autoFollowHmdEnabled && !autoAlignedOnce) {
            val h = latestHmdPos
            if (h != null && (abs(h.x) > 0.001f || abs(h.y) > 0.05f || abs(h.z) > 0.001f)) {
                autoAlignedOnce = true
                recenterToHmd("initial_hmd")
            }
        }
        // Warm up the independent collision map even while the wake switch is waiting.
        if(watchReady && (rescueReady || com.starcabin.spatial.BuildConfig.DEBUG || StarCabinStore.state.value.salvageTrips>0))
            roomMeshScanner?.refreshMap(android.os.SystemClock.elapsedRealtime(),latestHmdPos)
        if(rescueDone&&rescuePod.enabled){silverPose(simTime,1f,0f);rescuePod.place(rescuePodTarget())}
        val openingOnly=advanceOpening(elapsed)
        if(rescueReady&&!rescueDone){
            rescueSky.enabled=orbitCall&&first.leg!=Leg.CALL
            if(wake.finished&&orbitCall)flyRescue(sampleAge,elapsed)
            else {
                shipVesselRoot.enabled=!voyage3d.home.loaded&&wake.time>2.4f
                if(voyage3d.home.loaded)spaceGroup.enabled=false
                if(!wake.waiting)roomInput(StarCabinStore.state.value)
            }
            return
        }
        if(openingOnly)return
        val st = StarCabinStore.state.value
        val inSpace = st.mode == CabinMode.SPACE_CRUISE
        val onFootHangar = inSpace && st.explorationMode == ExplorationMode.ON_FOOT_HANGAR
        val onFootEuropa = inSpace && st.explorationMode == ExplorationMode.ON_FOOT_EUROPA
        val onWreck = inSpace && st.explorationMode == ExplorationMode.WRECK
        val onCourt=inSpace&&st.explorationMode==ExplorationMode.ON_FOOT_COURT
        val isOnFoot = onFootHangar || onFootEuropa || onWreck || onCourt
        val showHangarEnv = onFootHangar
        val showEuropaEnv = onFootEuropa
        val inBlackHole = inSpace && !showHangarEnv && !showEuropaEnv && st.fix.near == SectorId.BLACKHOLE_RUIN
        val openOrbit = inSpace

        if(onWreck && !suitCrossing && !StarCabinStore.busy) {
            val point=latestLeftPinchWorld?.takeIf{handsLive}?.let{stagePoint(it)}?.let{V(it.x,it.y,it.z)}
            suit.tick(elapsed,point,latestLeftPinchVal,st.cargo==Cargo.OPEN || latchStart!=null)
            if(st.fix.near==SectorId.SATURN_RINGS&&suit.docked!=(st.onFootWaypointIndex==1))
                StarCabinStore.setOnFootWaypoint(if(suit.docked)1 else 0,if(suit.docked)"货架 07" else "舱外漂行")
        }
        // Retain the MR stage and desk anchors. Never hide the cabin before the
        // live model has loaded. Panel input still drives the same pilot below.
        shipVesselRoot.enabled=!st.dockVolumeReady && (!waking || wake.time>.82f)
        shipRoll.enabled=!st.dockVolumeReady && (!waking || wake.time>2.48f)
        panel.tick(elapsed.coerceIn(0f,.12f),st)
        val picking=transit.world.approach?.aiming==true
        val glassBusy=deckFrame(inSpace&&!waking&&!st.detachedWindowsOpen&&!st.transmitting&&!st.exteriorView&&!st.dockRequested&&!st.dockVolumeReady&&!isOnFoot&&!gangway&&!suitCrossing&&!picking&&st.explorationMode==ExplorationMode.IN_COCKPIT,elapsed)
        updateGate((com.starcabin.spatial.BuildConfig.DEBUG||st.salvageTrips>0) && !waking && !picking && !isOnFoot && !gangway && !st.exteriorView &&
            !st.dockVolumeReady && !StarCabinStore.busy && tide?.occupied!=true &&
            !leftPinchGrabbingThrottle && !rightPinchGrabbingStick && !panel.held(0) && !panel.held(1) &&
            st.explorationMode==ExplorationMode.IN_COCKPIT,sampleAge,elapsed)
        val fingersActive=!glassBusy&&!usingWatch && !waking && !st.dockVolumeReady && !picking && handsLive && !StarCabinStore.busy && !st.exteriorView && st.explorationMode==ExplorationMode.IN_COCKPIT
        for(side in 0..1){
            val driving=if(side==0)leftPinchGrabbingThrottle else rightPinchGrabbingStick
            val tip=if(fingersActive && !driving && tide?.heldPiece(side)==null)handFrames.getOrNull(side)?.getOrNull(10) else null
            panel.finger(side,tip,inSpace)
        }
        if (!glassBusy && !usingWatch && !st.dockVolumeReady && !picking && !StarCabinStore.busy && !isOnFoot && !gangway && tide?.occupied!=true &&
            !waking && handsLive) processBareHandPinchMainThread(inSpace)
        else {leftPinchGrabbingThrottle=false;rightPinchGrabbingStick=false}

        // Smooth Room-Adaptive Starship Floorplan Morphing
        val morphK = (dt * 4.2f).coerceAtMost(1f)
        if(bridge){
            // The console footprint is metric. A large room must not push the levers off the desk.
            curShipScaleX=1f;curShipScaleZ=1f;curConsoleSpread=1f
        } else {
            curShipScaleX += (targetShipScaleX - curShipScaleX) * morphK
            curShipScaleZ += (targetShipScaleZ - curShipScaleZ) * morphK
            curConsoleSpread += (targetConsoleSpread - curConsoleSpread) * morphK
        }
        if (inSpace && !st.exteriorView) {
            cockpitGroup.scaleVec(curShipScaleX, if(waking)wake.console.coerceAtLeast(.004f) else 1.0f, curShipScaleZ)
            leftConsoleEntity?.place(Vector3(-0.416f * curConsoleSpread, 0.0f, 0.122f))
            rightConsoleEntity?.place(Vector3(0.416f * curConsoleSpread, 0.0f, 0.122f))
            flightStickEntity?.place(Vector3(0.416f * curConsoleSpread, 0.039f, 0.174f))
            throttleEntity?.place(Vector3(-0.465f * curConsoleSpread, 0.019f, 0.184f))
        } else {
            cockpitGroup.scaleVec(1.0f, 1.0f, 1.0f)
        }
        val seated=inSpace && !isOnFoot && !st.exteriorView && !suitCrossing
        val headYaw=if(seated)latestHmdRot?.let { r->
            val x=2f*(r.x*r.z+r.w*r.y)
            val z=1f-2f*(r.x*r.x+r.y*r.y)
            atan2(x,z)*(180f/PI.toFloat())-stageYawDeg
        }?:0f else 0f
        panel.turn(headYaw,if(seated)curShipScaleZ else 1f)
        fun fingertip(i:Int):Vector3?=if(fingersActive && !panel.held(i))handFrames.getOrNull(i)?.getOrNull(10) else null
        projection.raySelect(if(seated&&handsLive&&!glassBusy&&fingersActive)latestHmdPos else null,
            latestRightPinchWorld,latestRightPinchVal,latestLeftPinchVal,elapsed)
        projection.frame(elapsed.coerceIn(0f,.09f),st,orreryEntity,fingertip(0),fingertip(1),seated && tide?.occupied!=true){
            FlightChart.order(Drive.CRUISE,it)
        }
        val chartVisible=FlightChart.plan.value!=null
        if(inSpace)projectedRings.forEach { (part,_) ->part.enabled=!chartVisible }
        roomSafeDeckRing?.rotEuler(0f, simTime * 6f, 0f)

        // Pilot orders change a course and engine mode, never the ship position.
        val pilot=transit.world
        val flying=!waking && openOrbit && !isOnFoot && !suitCrossing && !gangway
        if(flying&&allCoreModelsLoaded)destination?.let{
            destination=null
            FlightChart.order(Drive.WARP,it)
        }
        val command=FlightChart.poll()
        if(!inSpace && (pilot.guided || pilot.speed>0 || pilot.bank!=0.0 || pilot.braking)){pilot.park()}
        if(flying && command!=null && (pilot.approach?.canLeave!=false||command.drive==Drive.BRAKE||command.drive==Drive.ORBIT||command.drive==Drive.SURFACE_PICK)){
            when(command.drive){
                Drive.RELEASE->pilot.release()
                Drive.BRAKE->{FlightChart.setJets();pilot.brake();StarCabinStore.setThrottle(0f)}
                Drive.NORMAL->pilot.normal()
                Drive.ORBIT->{FlightChart.setJets();pilot.approach?.orbit()}
                Drive.SURFACE_PICK->{
                    FlightChart.setJets();pilot.brake()
                    if(!picking)pilot.approach?.requestPick()
                    pickReleased=false;previousPick=null
                }
                else->command.target?.let{ destination->
                    val guide=command.drive!=Drive.PIN
                    if(guide){
                        StarCabinStore.setSteer(0f,0f)
                        StarCabinStore.setThrottle(1f)
                    }
                    pilot.aim(destination,guide,command.drive==Drive.WARP)
                }
            }
        }
        if(flying && saturnEntity!=null && hangarEnvModel!=null && europaEnvModel!=null && globe!=null){
            val input=StarCabinStore.state.value
            val wasLocal=pilot.approach
            if(wasLocal?.aiming==true){
                // The hand which pressed the window must be released first.
                // Sample the line of sight before thumb and index converge.
                val eye=latestHmdPos
                val tip=handFrames.getOrNull(1)?.getOrNull(10)
                if(!handsLive||eye==null||tip==null){
                    previousPick=null;pickReleased=false
                }else{
                    fun bodyOffset(v:Vector3):SpacePoint{
                        val q=spaceGroup.convertPositionFrom(stagePoint(v),stageRoot)
                        return Site.camp.project(Site.camp.origin+SpacePoint(q.x.toDouble(),q.y.toDouble(),q.z.toDouble()))
                    }
                    val start=bodyOffset(eye)
                    val ray=bodyOffset(tip)-start
                    if(latestRightPinchVal<.4f&&ray.length()>.16){
                        pickReleased=true;previousPick=ray
                    }else if(pickReleased&&latestRightPinchVal>.73f){
                        pickReleased=false
                        val ok=wasLocal.pointAt(start,previousPick?:ray)
                        StarCabinStore.setHandPinchStatus(if(ok)"航点已选，平移可接管" else "未指向月面，请重新对准")
                        if(ok)haptic(70,90,85)
                    }
                }
            }
            val latched=wasLocal?.parked==true
            pilot.jets=FlightChart.readJets()
            transit.advance(elapsed,input.throttle,input.steerX,input.steerY)
            if(wasLocal!==pilot.approach || latched!= (pilot.approach?.parked==true)){
                if(wasLocal!==pilot.approach || pilot.approach?.parked==true) {
                    FlightChart.setJets()
                    StarCabinStore.setSteer(0f,0f)
                }
                StarCabinStore.setThrottle(0f)
                StarCabinStore.publishFlight(pilot)
                if(pilot.approach?.parked==true)haptic(96,105,105)
            }
            publishClock+=elapsed
            if(publishClock>=(if(st.dockVolumeReady).029f else .10f) || command!=null || pilot.pinnedArrival!=null || input.warpActive!=pilot.jump || input.fix.near!=pilot.near){
                StarCabinStore.publishFlight(pilot)
                publishClock=0f
            }
            if(pilot.pinnedArrival!=null){
                CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME);haptic(80,86,72)
            }
        }else if(inSpace)transit.horizon(elapsed)
        if (flying && pilot.boost>.025) {
            warpTunnelNodes.forEachIndexed { i, bar ->
                bar.z+=dt*52f*bar.speedMul
                if(bar.z>3.5f)bar.z=-46f
                bar.entity.place(Vector3(bar.x,bar.y,bar.z))
                bar.entity.rotEuler(0f,0f,i*11f)
            }
        }else warpTunnelNodes.forEach { it.entity.place(HIDDEN_POS) }

        if (launchAnimating) {
            launchAnimProgress = (launchAnimProgress + dt * 0.80f).coerceAtMost(1f)
            StarCabinStore.updateLaunchProgress(launchAnimProgress)
            if (launchAnimProgress >= 1f) launchAnimating = false
        } else {
            launchAnimProgress = if (inSpace) 1f else 0f
        }

        roomInput(st)
        if(!inSpace) {
            transit.room(elapsed)
            if(!allCoreModelsLoaded)frameOfSky()
        }

        val throttleAngle = ((1f - st.throttle) * 50f).coerceIn(0f, 52f)
        throttleEntity?.rotEuler(throttleAngle, 0f, 0f)
        // Only the gimbal follows the hand. The mounting plate remains bolted down.

        if (!rightPinchGrabbingStick) StarCabinStore.centerStick(dt)

        lightAtDesk(st)
        if(orreryEntity?.selfEnabled==true) for((part,speed) in projectedRings) part.rotEuler(0f,simTime*speed,0f)
        relicEntities[DeskRelic.STATION_HOLO]?.rotEuler(0f, simTime * 24f, 0f)
        hangarCounterHolo?.rotEuler(0f, simTime * 28f, 0f)
        if (st.phonographPlaying && DeskRelic.MINI_PHONOGRAPH in st.collectedRelics) {
            relicEntities[DeskRelic.MINI_PHONOGRAPH]?.rotEuler(
                sin(simTime * 6f) * 2.2f, 22f + sin(simTime * 2.4f) * 14f, cos(simTime * 5.2f) * 1.8f,
            )
        }
        relicPopTimers.entries.toList().forEach { (relic, tLeft) ->
            val nextT = (tLeft - dt).coerceAtLeast(0f)
            if (nextT <= 0f) relicPopTimers.remove(relic) else relicPopTimers[relic] = nextT
            val pop = 1f + sin((nextT / 0.45f) * PI.toFloat()) * 0.24f
            relicEntities[relic]?.scaleTo(relic.displayScale * pop)
        }

        if(onCourt&&!gangway)exploreCourt(elapsed)
        else if(court.owner!=null)court.cancel()
        val exploringIce=onFootEuropa&&!gangway
        if(walkingIce&&!exploringIce)frost.leave()
        walkingIce=exploringIce
        if(exploringIce)updateFrost(elapsed)
        else frostView?.let{view->
            val a=pilot.approach
            if(inSpace&&a!=null&&a.ready&&a.site.ice&&a.clearance<85&&frost.flowers.isNotEmpty()){
                frost.viewFrom(a.frame,a.altitude)
                view.root.place(Vector3(0f,0f,0f))
                view.draw(frost,simTime,false)
                view.root.enabled=true
            }else view.root.enabled=false
        }
        if((onFootHangar||onFootEuropa)&&!gangway){
            val point=latestLeftPinchWorld?.takeIf{handsLive}?.let{stagePoint(it)}?.let{V(it.x,it.y,it.z)}
            if(onFootEuropa&&!frost.allowWalk)walker.stopDrag()
            else walker.walk(elapsed,point,latestLeftPinchVal)
            val at=walker.authored()
            curWalkPos=Vector3(at.x,at.y,at.z)
            if(onFootEuropa){
                trekClock+=elapsed
                if(trekClock>.4f){
                    trekClock=0f
                    StarCabinStore.setOnFootWaypoint(st.onFootWaypointIndex,"海拔 "+walker.elevation.toInt()+
                        " m · 爬升 "+walker.ascent.toInt()+" m · 舱门 "+SystemMap.distance(walker.distance))
                }
            }
        }
        val extTarget = if (inSpace && !isOnFoot && st.exteriorView) 1f else 0f
        exteriorBlend += (extTarget - exteriorBlend) * (dt * 4.5f).coerceAtMost(1f)

        when {
            onWreck || suitCrossing -> {
                deskRoot.place(desk.center)
                deskRoot.rotEuler(0f,0f,0f)
                val offset=suit.position
                shipVesselRoot.place(Vector3(-offset.x,-offset.y,-offset.z))
                shipVesselRoot.rotEuler(0f,0f,0f)
            }
            isOnFoot || gangway -> {
                deskRoot.place(desk.center);deskRoot.rotEuler(0f,0f,0f)
                val p=walker.offset(desk.center.y)
                shipVesselRoot.place(Vector3(-p.x,-p.y,-p.z))
                shipVesselRoot.rotEuler(0f,0f,0f)
            }
            exteriorBlend > 0.005f -> {
                val e = exteriorBlend * exteriorBlend * (3f - 2f * exteriorBlend)
                val bobY = sin(simTime * 0.9f) * 0.08f
                val orbitYaw = 126f + sin(simTime * 0.24f) * 8f
                shipVesselRoot.place(Vector3(-1.45f * e, (0.22f + bobY) * e, -5.8f * e))
                shipVesselRoot.rotEuler(14f * e, orbitYaw * e, (-5f - st.steerX * 8f) * e)
            }
            else -> {
                shipVesselRoot.place(Vector3(0f, 0f, 0f))
                shipVesselRoot.rotEuler(0f, 0f, 0f)
                deskRoot.rotEuler(0f, if (inSpace && !bridge) 0f else desk.yawDegrees, 0f)
            }
        }

        val rumbleAmp = when {
            pilot.boost>.01 -> 0f
            dysonPulseTimer > 0f -> sin(dysonPulseTimer * 18f) * 0.008f
            launchAnimating -> sin(launchAnimProgress * PI.toFloat()) * 0.011f
            else -> 0f
        }
        if (rumbleAmp > 0.0005f && !suitCrossing && !isOnFoot && tide?.occupied!=true) {
            deskRoot.place(Vector3(desk.center.x + sin(simTime * 54f) * rumbleAmp, desk.center.y + cos(simTime * 63f) * rumbleAmp * 0.8f, desk.center.z))
        } else if (!isOnFoot) {
            deskRoot.place(desk.center)
        }

        var visualDt=dt.coerceIn(.001f,.085f)
        tickSalvage(dt)
        if(tableReady) tide?.let { play->
            play.homeBridge=bridge
            play.frame(desk,if(inSpace&&!bridge) 0f else desk.yawDegrees,latestHmdPos)
            val live=!glassBusy&&!usingWatch&&!waking&&handsLive&&!st.dockVolumeReady&&!picking&&!onFootEuropa&&!onFootHangar&&!onCourt
            val frames=handFrames
            val left=if(live && !leftPinchGrabbingThrottle && !panel.held(0)) play.grip(0,latestLeftPinchWorld,latestLeftPinchVal,frames.getOrNull(0),onWreck) else null
            val right=if(live && !rightPinchGrabbingStick && !panel.held(1)) play.grip(1,latestRightPinchWorld,latestRightPinchVal,frames.getOrNull(1),onWreck) else null
            val shelf=if(onWreck && st.cargo==Cargo.OPEN && opening>1f) shelfPrizes[StarCabinStore.nextRelic(st.salvageTrips-1)] else null
            val now=android.os.SystemClock.elapsedRealtime()
            val realDt=if(lastTableFrame==0L) dt else ((now-lastTableFrame)/1000f).coerceIn(.001f,.085f)
            lastTableFrame=now
            visualDt=realDt
            play.tick(realDt,st,desk,left,right,shelf,lampCarrier,jarCarrier)
        }
        if(!meridian.playing)drawGloves(visualDt)
        // Smooth Holographic Teleport Arc + Ring (on foot)
        if (isOnFoot && teleportArcTimer > 0f) {
            teleportArcTimer = (teleportArcTimer - dt).coerceAtLeast(0f)
            val from = Vector3(0.26f, 1.10f, -0.35f)
            val to = Vector3(0.0f, -0.10f, -2.55f)
            teleportBeadNodes.forEachIndexed { i, bead ->
                val t = ((i + 0.5f) / teleportBeadNodes.size + (simTime * 0.65f) % (1f / teleportBeadNodes.size)).coerceIn(0f, 1f)
                val lift = sin(t * PI.toFloat()) * 0.65f
                bead.place(Vector3(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t + lift, from.z + (to.z - from.z) * t))
            }
            teleportRingEntity?.apply {
                place(Vector3(0.0f, -0.09f, -2.55f))
                rotEuler(0f, simTime * 42f, 0f)
            }
        } else {
            teleportBeadNodes.forEach { it.place(HIDDEN_POS) }
            teleportRingEntity?.place(HIDDEN_POS)
        }

        // Europa-IX Handheld 2K NASA Magnetic Core Extractor + Native GPU Attractor Particle Stream!
        if (onFootEuropa) {
            val rightHandWorld = latestRightPinchWorld ?: latestRightAimWorld
            val handStage = rightHandWorld?.let { runCatching { stageRoot.convertPositionFrom(it, null) }.getOrNull() }
            val toolPos = handStage ?: Vector3(0.30f, 1.22f + sin(simTime * 2.1f) * 0.012f, -0.48f)
            gravityExtractorEntity?.apply {
                enabled=extractActiveTimer>0f
                place(toolPos)
                rotEuler(6f + sin(simTime * 1.5f) * 1.8f, -16f, 0f)
            }

            if (sonarPulseTimer > 0f) {
                sonarPulseTimer = (sonarPulseTimer - dt).coerceAtLeast(0f)
                val p = 1f - (sonarPulseTimer / 2.6f)
                val diam = 1.4f + p * 26.0f
                sonarWaveRingEntity?.apply {
                    place(Vector3(0f, -0.06f, -1.0f))
                    rotEuler(0f, simTime * 28f, 0f)
                    scaleVec(diam, 1f, diam)
                }
            } else {
                sonarWaveRingEntity?.place(HIDDEN_POS)
            }

            europaNodes.forEach { node ->
                if (node.pulling) {
                    node.pullProgress += dt * 0.85f
                    val p = node.pullProgress.coerceIn(0f, 1f)
                    extractSourceStagePos = Vector3(
                        node.basePos.x - curWalkPos.x,
                        node.basePos.y - 0.12f + 0.30f + p * 1.25f,
                        node.basePos.z - curWalkPos.z,
                    )
                    node.entity.place(Vector3(node.basePos.x, node.basePos.y + p * 1.25f, node.basePos.z))
                    node.entity.rotEuler(0f, simTime * 175f, 0f)
                    if (p >= 1f) {
                        node.pulling = false
                        node.extracted = true
                        node.entity.place(node.basePos)
                        val unlocked = StarCabinStore.onEuropaRelicExtracted()
                        if (unlocked != null) {
                            relicPopTimers[unlocked] = 0.45f
                            anchorTrophyInRealHome(unlocked)
                        }
                        CabinSoundEngine.play(CabinSfx.SIGNAL_CHIME)
                        haptic(215, 220, 125)
                    }
                } else {
                    val pulseScale = if (sonarPulseTimer > 0f) 1.18f + 0.12f * sin(simTime * 11f) else 1.0f
                    val baseS = if (node.id == 0) 2.25f else 1.85f
                    node.entity.scaleTo(baseS * pulseScale)
                    node.entity.rotEuler(0f, simTime * 22f + node.id * 45f, 0f)
                }
            }

            if (extractActiveTimer > 0f) {
                extractActiveTimer = (extractActiveTimer - dt).coerceAtLeast(0f)
                val muzzleStage = Vector3(toolPos.x - 0.05f, toolPos.y + 0.04f, toolPos.z - 0.28f)
                vfxKit.updateExtractorStream(true, extractSourceStagePos, muzzleStage)
            } else {
                vfxKit.updateExtractorStream(false, extractSourceStagePos, toolPos)
            }
        } else {
            sonarWaveRingEntity?.place(HIDDEN_POS)
            gravityExtractorEntity?.place(HIDDEN_POS)
            vfxKit.updateExtractorStream(false, HIDDEN_POS, HIDDEN_POS)
        }

        // Directional sun and rim live in the inertial frame, even when the cockpit turns.
        shipRoll.rotEuler(0f,if(bridge)desk.yawDegrees else 0f,if(openOrbit)pilot.bank.toFloat() else 0f)
        shipPitch.rotEuler(if(openOrbit)-pilot.pitch.toFloat() else 0f,0f,0f)
        shipYaw.rotEuler(0f,if(openOrbit)pilot.yaw.toFloat() else 0f,0f)
        val walking=walker.frame?.takeIf{onFootEuropa&&!gangway}
        val tangent=walking?:pilot.approach?.takeIf{inSpace&&it.ready&&it.site.ice}?.frame
        val basis=tangent?.attitude()?:SpacePoint()
        geoRoll.rotEuler(0f,0f,basis.z.toFloat())
        geoPitch.rotEuler(-basis.y.toFloat(),0f,0f)
        geoYaw.rotEuler(0f,basis.x.toFloat(),0f)
        if (!inSpace) {
            updateOffAxisRecenterPill(dt)
            return
        }

        // Orbit motion in the stage frame
        panel.readout(transit,st,curConsoleSpread)
        // Inverse of R_y(-yaw) R_x(pitch) R_z(-bank), with a separate parent for
        // each axis. The tracked head remains in the original cabin coordinates.
        val eye=if(walking!=null)Site.camp.inertial(walking.n.point(walker.elevation)) else pilot.pos
        val offset=when{onWreck||suitCrossing->suit.position;walking!=null->V(0f,desk.center.y+.10f,0f);isOnFoot||gangway->walker.offset(desk.center.y);else->V()}
        shipRoll.place(Vector3(desk.center.x-offset.x,desk.center.y-offset.y,desk.center.z-offset.z))
        // Keep nearby structures to scale. For distant views project both the model
        // and its local offset into the same clipping range as the orbital bodies.
        fun placeSite(base:Entity,site:Site,far:Double){
            val d=site.origin-eye
            val r=d.length()
            base.enabled=r<far
            if(r>=far)return
            val ratio=if(r<74.0)1.0 else (74+108*(1-1/(1+kotlin.math.ln(r/74)*.33)))/r
            base.place(Vector3((d.x*ratio).toFloat(),(d.y*ratio).toFloat(),(d.z*ratio).toFloat()))
            base.scaleTo(ratio.toFloat())
        }
        placeSite(courtRoot,Site.court,7500.0)
        courtView?.let{view->
            if((Site.court.origin-eye).length()<7500){
                court.advance(if(onCourt&&!gangway)elapsed else 0f)
                view.draw(court,simTime)
            }
            view.souvenir(court,simTime,(st.lanternLit||court.remembered)&&!isOnFoot&&!gangway)
        }
        placeSite(pierRoot,Site.dock,7500.0)
        placeSite(iceAnchor,Site.camp,30000.0)
        val iceRange=(Site.camp.origin-eye).length()
        europaEnvGroup.enabled=iceRange<22000
        padLights?.enabled=iceRange<22000
        hangarBayLight?.intensity=if((Site.dock.origin-pilot.pos).length()<40)1550f else 0f
        europaOutpostLight?.intensity=if(iceRange<55)1420f else 0f
        globe?.update(eye)
        for((id,scale) in populations){
            val delta=eye*(-1.0/scale)
            stellar[id]?.place(Vector3(delta.x.toFloat(),delta.y.toFloat(),delta.z.toFloat()))
        }
        deckWeather?.update(transit.weather)
        if(openOrbit) {
            fun draw(e:Entity?,b:RingFlight.FlightBody){
                e?.place(Vector3(b.x,b.y,b.z))
                e?.scaleTo(b.scale)
                e?.rotEuler(b.pitch,b.yaw,b.roll)
            }
            draw(saturnEntity,transit.planet)
            draw(skydomeExteriorEntity,transit.relay)
            draw(blackholeEntity,transit.abyss);draw(lavaMoonEntity,transit.ember)
            stationRing?.rotEuler(0f,transit.habitatYaw,0f)
            stationScope?.rotEuler(0f,transit.scopeYaw,0f)
            val local=pilot.pos.length()<530
            passageIce?.enabled=local
            if(local)for(s in transit.streams)draw(icePieces[s.body.name],s.body)
            if(captureHands && lastPassTrace!=(pilot.seconds/2).toInt()){
                lastPassTrace=(pilot.seconds/2).toInt()
                Log.i(TAG,"CRUISE t=${pilot.seconds} pos=${pilot.pos} path=${pilot.metres} speed=${pilot.speed} range=${pilot.range()}")
            }
        }
        if(flying && !st.exteriorView){
            orbitalLighting=true
            sunKeyLight?.intensity=transit.keyIntensity
            val weight=transit.iceBounce
            glacialLight?.intensity=weight*56f
            if(weight>.001f)glacialSource?.place(Vector3(.57f*transit.bounceX,.44f,-.23f+.49f*weight))
        }else if(orbitalLighting){
            orbitalLighting=false;glacialLight?.intensity=0f
            lightMode=-1;lightAtDesk(st)
        }
        if (dysonPulseTimer>0f)dysonPulseTimer=(dysonPulseTimer-dt).coerceAtLeast(0f)

        updateOffAxisRecenterPill(dt)
    }

    private fun updateOffAxisRecenterPill(dt: Float) {
        val pill = recenterFollowEntity ?: return
        val hmd = latestHmdPos ?: return
        val rot = latestHmdRot ?: return
        val atCourt=StarCabinStore.state.value.explorationMode==ExplorationMode.ON_FOOT_COURT
        if(atCourt){
            pill.enabled=!gangway&&walker.atHatch()&&court.owner==null
            if(pill.enabled){
                val x=-(2f*(rot.x*rot.z+rot.w*rot.y))
                val z=-(1f-2f*(rot.x*rot.x+rot.y*rot.y))
                val yaw=atan2(-x,-z)
                pill.place(Vector3(hmd.x-sin(yaw)*.85f,hmd.y-.38f,hmd.z-cos(yaw)*.85f))
                pill.rotEuler(-18f,yaw*57.29578f,0f)
            }
            return
        }
        if (waking || !autoFollowHmdEnabled) {
            pill.enabled = false
            return
        }
        val dx = hmd.x - stageOrigin.x
        val dz = hmd.z - stageOrigin.z
        val distSq = dx * dx + dz * dz
        val fwdX = -(2f * (rot.x * rot.z + rot.w * rot.y))
        val fwdZ = -(1f - 2f * (rot.x * rot.x + rot.y * rot.y))
        val stageRad = Math.toRadians(stageYawDeg.toDouble())
        val sFwdX = -sin(stageRad).toFloat()
        val sFwdZ = -cos(stageRad).toFloat()
        val dot = fwdX * sFwdX + fwdZ * sFwdZ
        if (distSq > 1.35f || dot < 0.45f) {
            offAxisSec += dt
            if (offAxisSec > 1.5f) {
                val len = sqrt(fwdX * fwdX + fwdZ * fwdZ).coerceAtLeast(0.01f)
                val nx = fwdX / len
                val nz = fwdZ / len
                pill.place(Vector3(hmd.x + nx * 0.72f, hmd.y - 0.14f, hmd.z + nz * 0.72f))
                val yaw = Math.toDegrees(atan2(-nx.toDouble(), -nz.toDouble())).toFloat()
                pill.rotEuler(0f, yaw, 0f)
                pill.enabled = true
            }
        } else {
            offAxisSec = 0f
            pill.enabled = false
        }
    }

    fun dispose() {
        globe?.close();globe=null
        projection.close()
        panel.close()
        projectedRings.clear()
        tide?.dispose();tide=null
        StarCabinStore.ready(false)
        if (phaseOwnsInput) StarCabinStore.transmitting(false)
        if (StarCabinStore.state.value.hauling) { StarCabinStore.finishHaul(); logRecovery() }
        deskAnchor?.stop(); deskAnchor = null
        voyage3d.release()
        rescueNight?.close();rescueNight=null
        roomGate.close()
        roomMeshScanner?.stop(); roomMeshScanner = null
        homeMuseumKit?.stop(); homeMuseumKit = null
        roomAdaptiveKit?.stop(); roomAdaptiveKit = null
    }
}



