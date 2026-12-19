package com.starcabin.spatial.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.audio.CabinSoundEngine
import com.starcabin.spatial.model.*
import kotlin.math.abs
import kotlin.math.exp

/** The moving parts, ray targets and hand contacts all share the actual GLB pivots. */
internal class FlightPanel(private val bindHit:(Entity,Float)->Unit,private val feedback: (PilotKey)->Unit) {
    private val caps=mutableMapOf<PilotKey,Entity>()
    private val groups=mutableMapOf<Entity,MutableList<PilotKey>>()
    private val contact=Array(2){KeyContact()}
    private val last=FloatArray(PilotKey.entries.size){-10f}
    private val angle=FloatArray(last.size)
    private val brake=CruiseBrake()
    private var elapsed=0f
    private var bulbs:Entity?=null
    private var flame:Entity?=null
    private var gimbal:Entity?=null
    private var tunerDelta=0f
    private var lastDrag=-1f
    private var dragging:PilotKey?=null
    private val gauges=mutableMapOf<String,Entity>()
    private val preload=Array(2){FloatArray(PilotKey.entries.size)}
    fun fitInstruments(node:Entity,radio:Entity?) {
        fun index(e:Entity){
            e.getName()?.let { gauges[it]=e }
            e.getChildren().forEach(::index)
        }
        index(node)
        if(radio!=null)gauges["ReceiverSled"]?.let{
            it.getParent()?.removeChild(it);radio.addChild(it)
            it.place(Vector3(0f,.0305f,.0465f))
        }
        Log.i("CabinPanel","INSTRUMENTS "+gauges.keys)
    }
    fun turn(headYaw:Float,scaleZ:Float){
        val pose=swivel(headYaw)
        // Only the visual bucket moves. Do not steer the HMD or its world anchor.
        val z=(.583f+pose.travel)/scaleZ
        gauges["SeatRail"]?.place(Vector3(0f,0f,.681f/scaleZ))
        gauges["SeatSlide"]?.place(Vector3(0f,0f,z))
        gauges["PilotChair"]?.apply{place(Vector3(0f,0f,z));rotEuler(0f,pose.angle,0f)}
    }
    fun readout(flight:RingFlight,st:CabinState,spread:Float){
        val att=flight.attitude
        val speed=flight.relativeSpeed.coerceIn(0f,10f)
        gauges["RollCard"]?.rotEuler(0f,0f,att.bank.toFloat())
        gauges["SpeedNeedle"]?.rotEuler(0f,0f,135f-27f*speed)
        gauges["HeadingNeedle"]?.rotEuler(0f,0f,-att.yaw.toFloat())
        gauges["ThrustBar"]?.place(Vector3(.06772f*(st.throttle-.5f),0f,.00088f))
        gauges["PitchBar"]?.place(Vector3(.03515f*att.pitch.toFloat()/90f,0f,.00088f))
        val x=.416f*(spread-1f)
        gauges["BankBowl"]?.place(Vector3(-.471f-x,.07982f,.019281f))
        gauges["SpeedBowl"]?.place(Vector3(-.355f-x,.090465f,.008194f))
        gauges["ThrustBowl"]?.place(Vector3(.36f+x,.090627f,.040247f))
        val hz=when(st.station.ordinal){0->-.048f;1->-.019f;2->.018f;else->.044f}
        gauges["FrequencyBar"]?.place(Vector3(hz,0f,0f))
    }
    fun bind(node:Entity) {
        val name=node.getName().orEmpty()
        when(name){
            "CabinFilaments" -> bulbs=node
            "Flame" -> flame=node
            "Gimbal" -> gimbal=node
        }
        if(name.startsWith("Deck_")){
            val key=PilotKey.target("Interact_"+name)
            val parent=node.getParent()
            if(key!=null && parent!=null && key !in caps){
                caps[key]=node
                groups.getOrPut(parent){mutableListOf()}.add(key)
                node.setName("Interact_"+name)
                bindHit(node,key.radius)
                Log.i("CabinPanel","BOUND "+key.name+" "+caps.size)
            }
        }
        node.getChildren().forEach(::bind)
    }
    fun tap(id:String):Boolean {
        val key=PilotKey.target(id)?:return false
        if((key!=dragging || elapsed-lastDrag>.25f)&&contact.none{it.latch==key})applyKey(key)
        return true
    }
    fun drag(id:String,dx:Float,dy:Float):Boolean {
        val key=PilotKey.target(id)?:return false
        if(contact.any{it.latch==key})return true
        val edge=key!=dragging||elapsed-lastDrag>.25f
        dragging=key
        if(key!=PilotKey.Tuner){lastDrag=elapsed;if(edge)applyKey(key);return true}
        if(edge)tunerDelta=0f
        lastDrag=elapsed;tunerDelta+=dx+dy
        if(abs(tunerDelta)>.019f){applyKey(key,if(tunerDelta>0)1 else -1);tunerDelta=0f}
        return true
    }
    fun held(side:Int)=contact[side].latch!=null
    fun finger(side:Int,world:Vector3?,inSpace:Boolean){
        val touch=contact[side]
        val pad=preload[side];pad.fill(0f)
        if(world==null){touch.sample(null,false);return}
        var best=Float.MAX_VALUE
        var hit:PilotKey?=null
        var near=false
        for((parent,keys) in groups){
            if(!inSpace && !keys.first().radio)continue
            val p=runCatching {parent.convertPositionFrom(world,null)}.getOrNull()?:continue
            val tip=V(p.x,p.y,p.z)
            for(k in keys){
                if((tip-k.center).length()<.031f)near=true
                val travel=k.travel(tip)
                pad[k.ordinal]=travel
                if(travel<.68f)continue
                val r=k.distance(tip)
                if(r<best){best=r;hit=k}
            }
        }
        touch.sample(hit,near)?.let{applyKey(it)}
    }
    private fun applyKey(k:PilotKey,dir:Int=1){
        if(StarCabinStore.busy||elapsed-last[k.ordinal]<.235f)return
        val st=StarCabinStore.state.value
        if(!k.radio && st.mode!=CabinMode.SPACE_CRUISE || st.exteriorView ||
            st.explorationMode!=ExplorationMode.IN_COCKPIT)return
        last[k.ordinal]=elapsed
        when(k){
            PilotKey.Roof -> StarCabinStore.toggleEdison()
            PilotKey.Lamp -> StarCabinStore.toggleLantern()
            PilotKey.Receiver -> CabinSoundEngine.change{it.copy(music=!it.music)}
            PilotKey.Brake -> StarCabinStore.setThrottle(brake.toggle(st.throttle))
            else -> {
                val power=k.power
                if(power!=null)StarCabinStore.setThrottle(power)
                else {
                    val station=k.preset?.let{RadioStation.entries[it]}
                    if(station!=null)StarCabinStore.tuneStation(station)
                    else StarCabinStore.cycleStation(dir)
                    CabinSoundEngine.change{it.copy(music=true)}
                }
            }
        }
        feedback(k)
        Log.i("CabinPanel","PRESS "+k.name)
    }
    fun tick(dt:Float,st:CabinState) {
        elapsed+=dt
        val mix=CabinSoundEngine.mix.value
        brake.watch(st.throttle)
        if(bulbs?.selfEnabled!=st.edisonLit)bulbs?.enabled=st.edisonLit
        if(flame?.selfEnabled!=st.lanternLit)flame?.enabled=st.lanternLit
        gimbal?.rotEuler(-st.steerY*15f,0f,-st.steerX*18f)
        val a=1f-exp(-dt*26f)
        for((k,o) in caps){
            val push=elapsed-last[k.ordinal]<.096f
            val press=maxOf(preload[0][k.ordinal],preload[1][k.ordinal],if(push)1f else 0f)
            val on=when(k){
                PilotKey.Roof -> st.edisonLit
                PilotKey.Lamp -> st.lanternLit
                PilotKey.Receiver,PilotKey.Tuner -> mix.music
                PilotKey.Brake -> brake.saved!=null
                else -> if(k.radio)mix.music && k.preset==st.station.ordinal else abs(st.throttle-(k.power?:-1f))<.005f
            }
            val i=k.ordinal
            if(k.rocker || k==PilotKey.Tuner) {
                val target=if(k.rocker) (if(on)22f else -5f)-press*6f
                    else if(on)108f-st.station.ordinal*71f else 0f
                if(abs(target-angle[i])>.01f){
                    angle[i]+=a*(target-angle[i])
                    if(k.rocker)o.rotEuler(angle[i],0f,0f) else o.rotEuler(0f,0f,angle[i])
                }
            }else{
                val delta=maxOf(if(k.radio||k==PilotKey.Brake).004f*press else .0032f*press,
                    if(on){if(k.radio).002f else .0011f}else 0f)
                if(angle[i]!=delta){
                    angle[i]=delta
                    val v=k.center-k.outward*delta
                    o.place(Vector3(v.x,v.y,v.z))
                }
            }
        }
    }
    fun close(){gauges.clear();groups.clear();caps.clear();bulbs=null;flame=null;gimbal=null}
}
