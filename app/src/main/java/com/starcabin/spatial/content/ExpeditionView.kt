package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.Expedition
import com.starcabin.spatial.model.Expedition.Port
import kotlin.math.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal class ExpeditionView(val game:Expedition,private val ctx:android.content.Context) {
    private fun group(name:String)=Entity().apply {setName(name);components.set(TransformComponent());enabled=false}
    val world=group("ExpeditionWorld")
    val surround=group("StarCabinSurround")
    private val preview=android.os.Build.SUPPORTED_ABIS.any{it.startsWith("x86")}
    private val hands=if(preview)FieldHands(ctx) else null
    private val handFrame=group("ExpeditionHands").also{surround.addChild(it)}
    private val sight=surround
    private val seat=group("PilotYaw").also{sight.addChild(it);it.enabled=true}
    private val cabin=group("HomeInterior").also{seat.addChild(it)}
    private val controls=group("V87ControlFrame").also{cabin.addChild(it);it.enabled=false}
    private val barLights=group("V87BarLights").also{world.addChild(it);installBarLights(it)}
    private val lights=VoyageLighting(surround,controls)
    val exposure get()=optics.exposure
    var dial:Entity?=null
    private var orbits:Entity?=null
    private val solarRings=mutableListOf<Pair<Entity,Float>>()
    private var scanner:LandingScan?=null
    private val launchLight=com.starcabin.spatial.model.LaunchLight()
    private var starSky:StellarSky?=null
    private var starLevel=1f
    private var stick:Entity?=null
    private val grips=Array(2){com.starcabin.spatial.model.CockpitGrip()}
    private var gimbal:Entity?=null
    private var initialPower=0f
    private var power=0f
    private var latched=false
    private var lastThrust=false
    fun releaseControls(){
        grips.forEach{it.trackingLost()}
        game.handAxes(null,null,0f)
        latched=false
        gimbal?.rotEuler(0f,0f,0f)
    }
    fun driveAxes(climb:Float?):Float?{
        val throttle=grips[0]
        val stickGrip=grips[1]
        val baseline=climb?:if(game.thrust)1f else 0f
        if(!throttle.held&&(game.thrust!=lastThrust||climb!=null))power=baseline
        lastThrust=game.thrust
        if(throttle.held){
            if(!latched)initialPower=power
            power=(initialPower+throttle.travel).coerceIn(0f,1f)
        }
        latched=throttle.held
        val degrees=57.29578f
        lever?.rotEuler((1f-power)*50f,0f,0f)
        gimbal?.rotEuler(-stickGrip.tilt*.26f*degrees,0f,-stickGrip.steer*.32f*degrees)
        game.handAxes(if(climb==null&&latched)power else null,
            if(climb==null&&stickGrip.held)stickGrip.steer else null,stickGrip.tilt)
        return power.takeIf{latched}
    }
    fun grip(side:Int,point:Vector3?,strength:Float,dt:Float):String?{
        val grip=grips[side]
        val handle=if(side==0)lever else stick
        if(point==null||handle==null||!handle.enabledInHierarchy){grip.trackingLost();return null}
        val p=controls.convertPositionFrom(point,null)
        val pivot=controls.convertPositionFrom(Vector3(0f,0f,0f),handle)
        return grip.sample(dt,strength,p.x-pivot.x,p.y-pivot.y-.06f,p.z-pivot.z,side==0)
    }
    fun openingPanel(time:Float,visible:Boolean){
        if(active||!deckReady)return
        val on=visible&&time>=.83f&&cabin.selfEnabled
        dial?.enabled=on
        orbits?.enabled=on
        if(on)for((ring,speed) in solarRings){
            ring.enabled=true
            ring.rotEuler(0f,time*speed,0f)
        }
    }
    fun skyFrame(height:Float,period:Int,dt:Float,speed:Float,time:Float){
        val launch=period>=0
        launchLight.frame(if(launch)height else 85f,period)
        starLevel=launchLight.stars
        starSky?.exposure(starLevel)
        if(active)return
        if(!launch&&!optics.visible){
            val seated=surround.selfEnabled&&cabin.selfEnabled&&deckReady
            lights.set(seated,seated,Port.HOME)
            if(seated)lights.animate(optics,time,false,true)
            earth?.hideVeil()
            return
        }
        optics.step(dt,0f,if(launch)height*1000f else 0f,if(launch)speed else 0f)
        lights.ascent(launchLight,optics,launch,time)
        earth?.veil(surround,optics,time)
    }
    private val optics=com.starcabin.spatial.model.FlightOptics()
    private var glints:CabinGlints?=null
    var glintTexture:com.pico.spatial.core.ecs.resource.TextureResource?=null
    private var night:NightField?=null
    val home=V87Home()
    var earth:EarthV87?=null
    private var anchor:Vector3?=null
    fun release(){starSky?.close();glints?.close();scanner?.close();earth?.close();night?.close()}
    fun resetAnchor(){anchor=null}
    var lever:Entity?=null
    fun environment(eye:Vector3,angle:Float,space:Boolean,glass:Boolean,flight:Boolean){
        surround.enabled=space
        if(!space){lights.set(false,false,game.port);return}
        if(anchor==null)anchor=eye
        surround.place(anchor?:eye)

        cabin.enabled=glass
        if(active)lights.set(true,glass,game.port)
        val gaze=when(home.room){0->24f;2->14f;3->17f;else->13f}
        // Use the desktop neutral view only for the emulator. A real HMD supplies pitch.
        val pilot=glass&&(if(active)game.port!=Port.HOME&&game.port!=Port.REST else flight)
        sight.rotEuler(if(preview&&glass){if(pilot)15f else gaze}else 0f,(if(active)yaw else angle)*57.29578f,0f)
        // The window, desk, tracked controls and lamp share the same forward axis.
        cabin.place(if(pilot)Vector3(0f,-.43f,-.76f) else Vector3(0f,-.436f,-.59f))
    }
    val panel=group("ExpeditionPanel")
    private var boom1:Entity?=null
    private var boom2:Entity?=null
    private val parts=mutableMapOf<String,Entity>()
    private var previous=mutableSetOf<String>()
    private var now=mutableSetOf<String>()
    var ready=false
    var failed=false
    @Volatile var active=false
    private val path=ctx.assets.open("v87/race.bin").use {
        java.nio.ByteBuffer.wrap(it.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    }
    private var age=0f
    private var yaw=0f
    private var lastPort:Port?=null
    private var lastProgress=-1
    private var elapsed=0f
    private val staging=group("DeferredHome").also{cabin.addChild(it);it.enabled=false}
    private var firstHome:Entity?=null
    private var earlyFlight:kotlinx.coroutines.Deferred<Entity?>?=null
    fun prefetchShell(scope:kotlinx.coroutines.CoroutineScope,fetch:suspend (String,String,Entity,Boolean)->Entity?){
        earlyFlight=scope.async{fetch("v87/unfold.glb","FlightShell",staging,true)}
    }
    suspend fun prefetchHome(fetch:suspend (String,String,Entity,Boolean)->Entity?) {
        firstHome=fetch("v87/study.glb","OriginalCabin",cabin,true)
    }
    suspend fun load(load:(suspend (String,String,Entity,Boolean)->Entity?),prefetched:kotlinx.coroutines.Job?){
        night=NightField(surround)

        earth=runCatching{EarthV87(ctx,surround)}.onFailure{android.util.Log.e("StarCabinScene","EARTH_SURFACE",it)}.getOrNull()
        loadDeck(load,prefetched)
    }
    var bindTarget:(Entity,Float)->Unit={_,_->}
    private val restTarget=group("Interact_WarmSilver")
    fun silverOffset(point:Vector3):Vector3 {
        val local=world.convertPositionFrom(point,null)
        val feet=world.convertPositionFrom(Vector3(0f,0f,0f),restTarget)
        return Vector3(local.x-feet.x,local.y-feet.y+.092f,local.z-feet.z)
    }
    var onDeckReady:()->Unit={}
    var awaitFirstFlight:suspend ()->Unit={}
    var deckReady=false;private set
    private suspend fun loadDeck(fetch:suspend (String,String,Entity,Boolean)->Entity?,prefetched:kotlinx.coroutines.Job?)=coroutineScope {
        val pending=mutableMapOf<String,kotlinx.coroutines.Deferred<Entity?>>()
        fun queue(path:String,name:String,parent:Entity,lit:Boolean){
            pending[path]=async { fetch(path,name,parent,lit) }
        }

        val flight=earlyFlight?:async{fetch("v87/unfold.glb","FlightShell",staging,true)}
        val instrument=group("V87Instrument").also{controls.addChild(it);it.enabled=true}
        queue("models/prop_solar_orrery.glb","Interact_FieldDial",instrument,true)
        val desk=listOf("console_left_avionics","console_right_avionics","prop_flight_stick","prop_throttle_lever","prop_brass_lantern","prop_vintage_radio","prop_camp_mug")
        for((i,path) in desk.withIndex()) queue("models/$path.glb",if(i==3)"Interact_Climb" else "DeskItem$i",controls,true)
        prefetched?.join()
        val homeModel=firstHome?:fetch("v87/study.glb","OriginalCabin",cabin,true)?:run{failed=true;return@coroutineScope}
        firstHome=null
        home.bind(ctx,homeModel)
        val sky=StellarSky(surround)
        starSky=sky
        sky.exposure(starLevel)
        sky.attach(ctx)
        val hull=flight.await()?:run{failed=true;return@coroutineScope}
        home.attach(hull,false)
        val rooms=async{
            val extra=fetch("v87/rooms.glb","RoomVariants",staging,true)
            if(extra==null)failed=true else home.attach(extra,true)
        }
        val berth=group("V87DockedShip").also{barLights.addChild(it)}
        home.berthShip(berth)
        berth.enabled=true
        suspend fun load(path:String,name:String,parent:Entity,lit:Boolean):Entity? {
            val request=pending.remove(path)
            return if(request!=null)request.await() else fetch(path,name,parent,lit)
        }
        bindDeck(::load,desk,instrument){
            awaitFirstFlight()
            queue("models/expedition.glb","ExpeditionKit",world,true)
            queue("v87/canyon.glb","Canyon",world,true)
            queue("v87/seal.glb","EventHorizon",world,false)
            queue("v87/trail.glb","VoyageConstellation",world,false)
            queue("models/dyson_court.glb","FieldDeck",world,true)
            queue("models/ark.glb","FieldShip",world,true)
            queue("v87/fields.glb","ExplorationSites",world,true)
            queue("models/saloon_native.glb","Voyage_saloon",world,true)
            queue("models/space_blackhole_dyson.glb","Voyage_hole",world,false)
            queue("models/silver.glb","Voyage_pet",world,true)
            queue("models/space_lava_moon.glb","Voyage_lava",world,false)
        }
        rooms.await()
    }
    private suspend fun bindDeck(load:suspend (String,String,Entity,Boolean)->Entity?,desk:List<String>,instrument:Entity,startDestinations:suspend ()->Unit){
        for((i,path) in desk.withIndex()){
            val e=load("models/$path.glb",if(i==3)"Interact_Climb" else "DeskItem$i",controls,true)?:run{failed=true;return}
            home.addControl(e,i)
            if(i==4)glintTexture?.let{texture->
                glints=CabinGlints(texture).also{it.attach(e,instrument);it.attachSaloon(barLights)}
                lights.attachWick(e)
            }
            if(i==3)lever=e
            if(i==2){
                stick=e
                fun locate(n:Entity){
                    if(n.getName()=="Gimbal")gimbal=n
                    n.getChildren().forEach(::locate)
                }
                locate(e)
            }
        }
        dial=load("models/prop_solar_orrery.glb","Interact_FieldDial",instrument,true)?:run{failed=true;return}
        fun bindRings(node:Entity){
            val speed=when(node.getName()){
                "Projection"->{orbits=node;0f}
                "Orbit_01"->22f;"Orbit_02"->15f;"Orbit_03"->10f;"Saturn"->8f;else->0f
            }
            if(speed!=0f)solarRings+=node to speed
            node.getChildren().forEach(::bindRings)
        }
        dial?.let{bindRings(it);it.enabled=false}
        instrument.place(Vector3(0f,0f,-.225f))
        scanner=LandingScan(instrument)
        home.draw(-1f)
        controls.enabled=true
        world.addChild(restTarget)
        bindTarget(restTarget,.143f)
        onDeckReady()
        deckReady=true
        android.util.Log.i("StarCabinScene","V87_DECK_READY")
        startDestinations()
        val kit=load("models/expedition.glb","ExpeditionKit",world,true)?:run{failed=true;return}
        fun scan(e:Entity){
            val name=e.getName()
            if(name in roots){parts[name]=e;e.enabled=false}
            else e.getChildren().forEach(::scan)
        }
        scan(kit)
        fun bindArm(e:Entity){
            when(e.getName()){
                "Arm_Boom1"->boom1=e
                "Arm_Boom2"->boom2=e
            }
            e.getChildren().forEach(::bindArm)
        }
        parts["Robotic_Arm"]?.let(::bindArm)
        val track=load("v87/canyon.glb","Canyon",world,true)?:run{failed=true;return}
        scan(track)
        val seal=load("v87/seal.glb","EventHorizon",world,false)?:run{failed=true;return}
        fun bindSeal(e:Entity){
            val name=e.getName()
            if(name=="MainSeal"||name=="AncientRing"||name.startsWith("Rotor")){
                parts[name]=e;e.enabled=false
            }
            e.getChildren().forEach(::bindSeal)
        }
        bindSeal(seal)
        val trail=load("v87/trail.glb","VoyageConstellation",world,false)?:run{failed=true;return}
        fun bindRoute(e:Entity){
            val label=e.getName()
            if(label.startsWith("Waypoint")||label.startsWith("Trail")){
                parts[label]=e;e.enabled=false
            }
            e.getChildren().forEach(::bindRoute)
        }
        bindRoute(trail)
        check(parts.keys.count{it.startsWith("Waypoint")}==9)
        for((key,path) in mapOf("FieldDeck" to "dyson_court","FieldShip" to "ark")){
            val part=load("models/$path.glb",key,world,true)?:run{failed=true;return}
            part.enabled=false;parts[key]=part
        }
        game.trip.floorHeight=::ground
        val fields=load("v87/fields.glb","ExplorationSites",world,true)?:run{failed=true;return}
        fun bindField(e:Entity){
            val name=e.getName()
            if(name.startsWith("Field")){parts[name]=e;e.enabled=false}
            else e.getChildren().forEach(::bindField)
        }
        bindField(fields)
        check(listOf("Cave","Garden","Tower","Reef","Basalt","Pod0","WingR0").all{"Field"+it in parts})
        // Publish readiness only after the saloon, companion and planets are loaded.
        for((key,asset) in mapOf("saloon" to "saloon_native","hole" to "space_blackhole_dyson","pet" to "silver","lava" to "space_lava_moon")){
            val e=load("models/$asset.glb","Voyage_$key",world,key=="pet"||key=="saloon")?:continue
            e.enabled=false;parts[key]=e
        }
        if(hands!=null){
            for(i in 0..1){
                val file=if(i==0)"eva_glove_port" else "eva_glove"
                val e=load("models/$file.glb","GloveExpedition$i",handFrame,true)?:continue
                runCatching{hands?.bind(i,e)}.onFailure{e.enabled=false;android.util.Log.e("StarCabinScene","V87_HAND_ERROR",it)}
            }
        }
        val missing=(roots+setOf("saloon","hole","pet","lava"))-parts.keys
        if(missing.isNotEmpty()){android.util.Log.e("StarCabin","Expedition missing $missing");failed=true}
        ready=!failed&&parts.containsKey("Bar_Interior_Kit")&&parts.containsKey("Boost_Ring")
        android.util.Log.i("StarCabinScene","EXPEDITION_KIT ready=$ready models="+parts.size)
    }
    private val roots=("CliffField Stator0 Stator1 Stator2 Stator3 Stator4 Stator5 Stator6 Stator7 Alien_AeroCrest Alien_Basalt Alien_BoneVane Alien_Methane Bar_Interior_Kit Boost_Ring Cabin_Aquarium Drink_Cocktail Drink_Latte Fish_Dart Fish_Medusa Loot_AmethystGeode Loot_BrassAstrolabe Loot_FiligreeOrb Loot_RaceTrophy Loot_RelicCapsule Loot_SingularityCore Prop_FishFoodTin Racer_Crimson Racer_Manta Robotic_Arm Scrap_ContainerHalfL Scrap_ContainerHalfR Scrap_Satellite Warehouse_Alcove Warehouse_Door Gate1 Gate2 Gate3 Gate4 Gate5 Gate6 Gate7 BlueWing Lock1 Lock2 Lock3 Shoal1 Shoal2 Shoal3 Shoal4 EarthGlobe CloudLayer OceanWorld").split(" ").toSet()
    fun open(eye:Vector3,angle:Float){
        yaw=angle;anchor=eye
        world.place(eye);world.rotEuler(0f,yaw*57.29578f,0f)
        active=true;lastPort=null;world.enabled=true
    }
    fun close(){earth?.hideVeil();scanner?.frame(game.trip,false,0f);dial?.enabled=false;optics.reset();lights.set(false,false,game.port);handFrame.enabled=false;earth?.hideWater();world.enabled=false;panel.enabled=false;active=false}
    var panelScale=1f
    fun placePanel(eye:Vector3,angle:Float,low:Boolean=false,above:Boolean=false){
        panel.enabled=true
        // Keep the angular size unchanged while clearing the desk during launch too.
        val ratio=if(!active || cabin.selfEnabled || game.trip.aboard).735f else 1f
        panel.scaleTo(panelScale*ratio)
        panel.place(Vector3(eye.x-sin(angle)*.72f*ratio,eye.y-(if(above) -.145f else if(low) .154f else .14f)*ratio,eye.z-cos(angle)*.72f*ratio))
        panel.rotEuler(if(above) 17f else -17f,angle*57.29578f,0f)
    }
    private fun show(key:String,x:Float,y:Float,z:Float,s:Float=1f,angle:Float=0f){
        val e=parts[key]?:return
        now.add(key);if(key !in previous)e.enabled=true
        e.place(Vector3(x,y,z));e.scaleTo(s);e.rotEuler(0f,angle,0f)
    }
    private fun finish(){
        for(k in previous)if(k !in now)parts[k]?.enabled=false
        val tmp=previous;previous=now;now=tmp;now.clear()
    }
    fun launch(eye:Vector3,angle:Float,t:Float){
        world.place(eye);world.rotEuler(0f,angle*57.29578f,0f);world.enabled=true
        val f=(t/8f).coerceIn(0f,1f)
        show("EarthGlobe",0f,-20f-8f*f,-9f-14f*f,20f,245f+4*f)
        show("CloudLayer",0f,-20f-8f*f,-9f-14f*f,20.65f,247f+4*f)
        finish()
    }
    private val elevations by lazy {
        ctx.assets.open("v87/heights.bin").use {
            java.nio.ByteBuffer.wrap(it.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        }
    }
    private fun ground(x:Float,z:Float):Float {
        val u=(x+96).coerceIn(0f,191.99f);val v=(z+144).coerceIn(0f,191.99f)
        val j=(if(game.port==Port.OCEAN)193*193 else 0)+v.toInt()*193+u.toInt()
        fun row(i:Int)=elevations[i]+(elevations[i+1]-elevations[i])*(u-u.toInt())
        return row(j)+(row(j+193)-row(j))*(v-v.toInt())
    }
    private fun field(t:Float){
        val f=game.trip
        val eye=if(f.deck)f.y else if(f.aboard)max(ground(f.x,f.z),if(game.port==Port.OCEAN)f.water else -999f)+f.altitude+3.4f else when(game.port){
            Port.RUIN->f.y
            Port.OCEAN->if(f.boat)f.water+1.05f else max(ground(f.x,f.z)+1.55f,f.water+.75f)
            else->ground(f.x,f.z)+1.55f+f.y
        }
        fun item(key:String,x:Float,y:Float,z:Float,s:Float=1f,rot:Float=0f)=show("Field"+key,x-f.x,y-eye,z-f.z,s,rot)
        if(f.deck){
            item("Deck",0f,0f,0f);item("Airlock",14.8f,1.35f,-5f)
            show("hole",-f.x,3f,-180f-f.z,1f,t*.9f)
            return
        }
        if(!f.aboard&&game.port!=Port.RUIN){
            val sx=f.ship.x;val sz=f.ship.z
            val sy=max(ground(sx,sz),if(game.port==Port.OCEAN)f.water else -999f)
            item("Ship",sx,sy+2.4f,sz,.25f)
            if(f.floats)item("Pontoons",sx,sy+1.1f,sz)
            if(f.anchored)item("Anchor",sx,sy-.7f,sz-2.35f)
        }
        when(game.port){
            Port.EMBER->{
                item("Basalt",0f,0f,0f)
                item("Cave",-14f,ground(-14f,-44f)-.35f,-44f,1f,17.65f)
                item("Sun",f.x-77f,eye+51f,f.z-145f,15f)
                if(f.pocket)f.vein?.let{show("Loot_AmethystGeode",it.x-f.x,ground(it.x,it.z)+.55f-eye,it.z-f.z,3f,t*12)}
                f.branches.forEachIndexed{i,p->
                    item("Fern$i",p.x,ground(p.x,p.z),p.z,((f.time-p.y)*1.25f).coerceIn(.05f,1f),atan2(p.x-(f.vein?.x?:-14f),p.z-(f.vein?.z?:-44f))*57.29578f)
                }
                for(i in 0..16){
                    val h=(t*.65f+i*.79f)%5
                    item("Snow$i",f.x+sin(i*12f+t*.15f)*3,eye+h-1.5f,f.z+cos(i*7f)*4,.32f,t*25+i)
                }
                if(f.snow)item("Snow17",f.x+.65f*sin(f.angle)+.24f*cos(f.angle),eye-.13f,f.z-.65f*cos(f.angle)+.24f*sin(f.angle),1f,t*48)
                for(i in 0..31){
                    val x=if(i<16)-6f else -11f;val z=if(i<16)-17f else -31f
                    val h=(i*.41f+t*1.4f)%6;val a=h*2+t
                    item("Dust$i",x+sin(a),ground(x,z)+h,z+cos(a),2.6f)
                }
            }
            Port.OCEAN->{
                item("Reef",0f,0f,0f);if(earth?.ocean(world,f,eye)!=true)item("Sea",0f,f.water+.045f*sin(t*1.8f),0f)
                item("Tower",0f,0f,0f);item("Bell",0f,ground(0f,-84f),-84f)
                parts["FieldBell"]?.rotEuler(0f,0f,sin(t*6)*f.bell*.7f)
                item("Sun",f.x-47,eye+33.5f+5.5f*sin(t*.02f),f.z-250,22f);item("Blue",f.x+43,eye+45.5f+4.8f*cos(t*.025f),f.z-250,15.5f)
                if(!f.high&&"潮汐海珀" !in f.finds)item("Amber",0f,1f+.05f*sin(t),-84f,1f,t*30)
                item("Boat",if(f.boat)f.x else 3.4f,f.water+.08f*sin(t*2),if(f.boat)f.z else -5f,1f,if(f.boat)-f.angle*57.29578f else 0f)
                val a=f.skip;val dx=sin(f.bearing);val dz=-cos(f.bearing)
                if(a<2.4f)item("Stone",f.cast.x+dx*a*10,f.water+.7f*abs(sin(a*10.472f)),f.cast.z+dz*a*10)
                for(i in 0..7){
                    val age=a-(i+1)*.3f
                    if(age in 0f..2.3f)item("Ripple$i",f.cast.x+dx*(i+1)*3,f.water+.06f,f.cast.z+dz*(i+1)*3,.1f+age*1.6f)
                }
                if(a in 1f..17f)for(i in 0..4){
                    val u=((a-1-.32f*i)/13).coerceIn(0f,1f)
                    val x=(f.cast.x+dx*15)*(1-u)+sin(u*PI.toFloat())*(7+i)+cos(a-1+i)*2.6f
                    val z=(f.cast.z+dz*15)*(1-u)-84*u+sin(a-1+i)*2.3f
                    val side=if(i%2==0)1f else -1f
                    var surf=x
                    for(j in 0..28){
                        if(ground(surf,z)<f.water-.12f)break
                        surf+=side*.45f
                    }
                    if(ground(surf,z)<f.water)item("Ray$i",surf,f.water+.04f+.09f*sin(t*3+i),z,1-i*.065f,15f*cos(t+i))
                }
            }
            Port.RUIN->{
                item("Garden",0f,0f,0f)
                val gap=if(f.chamber)1.55f else .38f
                item("Left",7.31f,.1f,-gap);item("Right",7.31f,.1f,gap)
                for(i in 0..6)if("种荚${i+1}" !in f.finds){val q=f.pod(i);item("Pod$i",q.x,q.y,q.z,1f,23*t+i*30)}
                fun ribbon(i:Int,u:Float){
                    val h=sin(u*PI.toFloat());val a=u*11+t
                    item("Dust$i",f.from.x+(7.4f-f.from.x)*u,f.from.y*(1-u)+h*sin(a),f.from.z*(1-u)+h*cos(a))
                }
                if(f.guide>=0)for(i in 0..31)ribbon(i,i/31f)
                for(i in 0..15){
                    val a=i*1.17f+t*.47f
                    val u=if(f.guide<0)0f else ((f.guide-.045f*i)/2.4f).coerceIn(0f,1f)
                    val x=cos(a)*3.4f*(1-u)+u*7.4f
                    val y=(.8f+sin(a*1.4f)*2)*(1-u);val z=sin(a)*3.4f*(1-u)
                    for(l in 0..1){
                        val key=(if(l==0)"WingL" else "WingR")+i
                        item(key,x,y,z)
                        parts["Field$key"]?.rotEuler(0f,-a*57.3f,(if(l==0)-1 else 1)*sin(t*13+i)*45)
                    }
                }
            }
            else->Unit
        }
    }
    private fun exhibit(name:String,x:Float,y:Float,z:Float,t:Float){
        val key=when(name){
            "星笼镂金球"->"Loot_FiligreeOrb";"静默奇点核心"->"Loot_SingularityCore"
            "黄铜浑天星仪"->"Loot_BrassAstrolabe";"星环冠军金杯"->"Loot_RaceTrophy"
            "八角异星秘匣"->"Loot_RelicCapsule"
            "测风矿物枝"->"FieldFern0";"紫晶簇"->"Loot_AmethystGeode"
            "潮汐海珀"->"FieldAmber";"穿越钟拱"->"FieldBell"
            "领航星蝶"->"FieldWingL0";"黑星轨迹"->"Loot_SingularityCore";else->"FieldPod0"
        }
        val s=when(key){"FieldBell"->.12f;"FieldFern0"->.24f;"Loot_AmethystGeode"->2f;else->1f}
        show(key,x,y-if(key=="FieldBell").62f else 0f,z,s,t)
        if(key=="FieldWingL0")show("FieldWingR0",x,y,z,s,t)
    }


    fun frame(dt:Float){
        val p=game.port
        barLights.enabled=p==Port.BAR||p==Port.SHOP
        if(barLights.enabled)barLights.place(Vector3(-game.barX,-1.55f,-game.barZ))
        if(p!=Port.OCEAN)earth?.hideWater()
        val race=p==Port.RACE&&game.flying
        val pilot=preview&&(!game.trip.active||game.trip.aboard)&&p!=Port.BAR&&p!=Port.SHOP&&p!=Port.HOME&&p!=Port.REST
        restTarget.enabled=p==Port.REST && !game.preview && game.crew
        if(restTarget.enabled)restTarget.place(Vector3(0f,.042f+.012f*sin((age+dt)*2),-.68f))
        val pose=when{
            p==Port.REST->2
            game.trip.active&&!game.trip.aboard&&!game.trip.plate->1
            pilot->0
            else->-1
        }
        handFrame.enabled=hands!=null&&pose>=0
        if(handFrame.enabled)hands?.draw(age,pose,game.trip.snow||game.trip.grip)
        world.rotEuler((if(pilot)15f else 0f)-(if(race)game.pitch*57.29578f else 0f),(yaw+if(race)game.heading else if(game.trip.active)game.trip.angle else 0f)*57.29578f,0f)
        if(lastPort!=p||lastProgress!=game.progress){elapsed=0f;lastProgress=game.progress;lastPort=p}
        elapsed+=dt;age+=dt
        val f=game.trip
        val scanning=f.aboard&&f.active&&!f.deck&&f.altitude>0f&&f.altitude<680f
        val on=cabin.selfEnabled&&!game.folded
        dial?.enabled=on
        orbits?.enabled=on&&!scanning
        for((ring,speed) in solarRings){
            ring.enabled=on&&!scanning&&(speed!=8f||p==Port.MAP||p==Port.HOME)
            if(ring.selfEnabled)ring.rotEuler(0f,age*speed,0f)
        }
        scanner?.frame(f,on&&scanning,dt)
        optics.step(dt,if(race)game.boost.coerceIn(0f,1f) else 0f,if(scanning)f.altitude else 0f,if(f.descending)5f+.55f*f.altitude else 0f)
        lights.animate(optics,age,scanning,!scanning||f.canLand(f.pad()))
        earth?.veil(surround,optics,age)
        val t=age;val a=(elapsed*1.6f).coerceAtMost(1f)
        
        when(p){
            Port.MAP->{
                show("EarthGlobe",-4f,-7f,-18f,8f,245f+t*.4f)
                show("CloudLayer",-4f,-7f,-18f,8.12f,246f+t*.7f)
                if(game.crew)show("pet",.37f,-.09f+.01f*sin(t*2),-.96f,1f)
            }
            Port.BAR,Port.SHOP->{
                val people=listOf("科拉-弦","砾脉","风棘","诺亚-烷")
                val models=listOf("Alien_BoneVane","Alien_Basalt","Alien_AeroCrest","Alien_Methane")
                val index=people.indexOf(game.focus)
                val xs=floatArrayOf(-3.29f,3.22f,1.03f,-1.03f)
                val zs=floatArrayOf(-.07f,-.18f,-2.04f,-2.04f)
                val angles=floatArrayOf(90f,-97.2f,-64.171f,65.317f)
                val scales=floatArrayOf(1.13f,1.28f,1f,1f)
                glints?.drift(barLights,t)
                show("saloon",-game.barX,-1.55f,-game.barZ)
                for(i in people.indices){
                    val bob=if(index==i&&game.talking).018f*sin(12*t) else .006f*sin(t*2+i)
                    show(models[i],xs[i]-game.barX,-1.55f+bob,zs[i]-game.barZ,scales[i],angles[i])
                }
                if(game.drink.isNotEmpty()){
                    val push=when(game.current?.lastOrNull()){'1'->0f;'2'->.35f;else->1f}
                    show(if(game.drink=="ice")"Drink_Cocktail" else "Drink_Latte",.24f,-.18f,-1.25f+push*.49f,1.35f)
                }
                if(p==Port.SHOP)show("Loot_BrassAstrolabe",.41f,.06f,-1.4f,2f,t*17)
            }
            Port.RACE,Port.DARK->{
                if(game.flying){
                    for(i in game.progress until game.gates.size){
                        val g=game.gates[i]
                        val dz=g.z-game.z
                        if(p==Port.DARK&&i>game.progress)continue
                        val key=if(p==Port.RACE)"Stator$i" else if(i==0)"Boost_Ring" else "Gate$i"
                        show(key,g.x-game.x,g.y-game.y,-dz,if(p==Port.RACE)1.05f else g.radius/10)
                        if(p==Port.RACE){
                            val next=game.gates.getOrNull(i+1)
                            val dx=(next?.x?:g.x)-g.x;val dy=(next?.y?:g.y)-g.y
                            val forward=(next?.z?:g.z+120f)-g.z
                            parts[key]?.rotEuler(-atan2(dy,hypot(dx,forward))*57.29578f,atan2(dx,-forward)*57.29578f,game.clock*(if(i==game.progress)1.8f else .45f)*(if(i%2==1)57.29578f else -57.29578f))
                        }
                    }
                    if(p==Port.DARK){
                        val g=game.gates[game.progress]
                        show("pet",((g.x-game.x)*.042f).coerceIn(-.5f,.5f),((g.y-game.y)*.04f).coerceIn(-.12f,.44f)+.04f*sin(3*t),-1.24f,1.15f,180f)
                    }else{
                        show("CliffField",-game.x,-game.y,game.z)
                        game.opponents.forEachIndexed{i,u->
                            val n=(4096*u).roundToInt()*3;val j=min(4096*3,n+246)
                            val key=listOf("Racer_Manta","Racer_Crimson","BlueWing")[i]
                            show(key,path[n]+game.laneX[i]-game.x,path[n+1]+game.laneY[i]-game.y,path[n+2]+game.z,1.25f)
                            val dx=path[j]-path[n];val dz=path[j+2]-path[n+2]
                            parts[key]?.rotEuler(-atan2(path[j+1]-path[n+1],hypot(dx,dz))*57.29578f,atan2(dx,dz)*57.29578f,sin(game.clock*2.2f+game.laneX[i])*12.605f)
                        }
                    }
                }else show(if(game.rank<=2)"Loot_RaceTrophy" else "Racer_Manta",0f,.04f,-1.42f,if(game.rank<=2)2.6f else .09f,t*18)
            }
            Port.SCRAP->{
                if(game.progress==0)show("Scrap_Satellite",.5f,.28f,-3.8f,1f,t*8)
                else for(side in listOf(-1,1))show(if(side<0)"Scrap_ContainerHalfL" else "Scrap_ContainerHalfR",side*(1.15f+if(game.progress==2)a else 0f),.2f,-5f,1f)
                if(game.progress==2)show("Loot_RelicCapsule",0f,0f,-3.5f+2.3f*a,2f,age*22)
            }
            Port.ANCHOR->{
                show("MainSeal",0f,.3f,-19f)
                parts["MainSeal"]?.rotEuler(10.886f,(-.32f+.13f*sin(t*.32f))*57.29578f,6.303f)
                show("AncientRing",0f,17f,-144f)
                parts["AncientRing"]?.rotEuler(55.004f,18.335f,(.08f+t*.004f)*57.29578f)
                show("Rotor0",0f,0f,0f)
                parts["Rotor0"]?.rotEuler(0f,0f,-.15f*t*57.29578f)
                if(game.progress<2)for(i in 0..2){
                    val key="Rotor"+(i+1)
                    show(key,0f,0f,.12f*sin(t*.83f+i*2.1f),1f+.088f*game.progress*.55f)
                    parts[key]?.rotEuler(0f,0f,i*120f+t*.091f*57.29578f)
                }
                if(game.calibration>0f){
                    val reach=sin((game.calibration/1.85f).coerceIn(0f,1f)*PI.toFloat())
                    show("Robotic_Arm",1.22f,-.46f,-2.05f,.82f)
                    parts["Robotic_Arm"]?.rotEuler(4.58366f,134.0721f,0f)
                    boom1?.rotEuler(0f,0f,(.22f+.62f*reach)*57.29578f)
                    boom2?.rotEuler(0f,0f,(-.78f+.65f*reach)*57.29578f)
                }
            }
            Port.RUIN,Port.EMBER,Port.OCEAN->field(t)
            Port.REST,Port.HOME->{
                if(game.trip.selected.isNotBlank()){
                    exhibit(game.trip.selected,0f,.12f,-.81f,game.trip.spin+8*t)
                    finish();return
                }
                if("测风矿物枝" in game.displayed)exhibit("测风矿物枝",-.62f,.18f,-1.28f,sin(t)*7)
                if("潮汐海珀" in game.displayed)exhibit("潮汐海珀",.41f,-.14f,-1.17f,t*7)
                if("领航星蝶" in game.displayed)exhibit("领航星蝶",-.32f,.15f+.04f*sin(t*3),-.93f,t*22)
                show("EarthGlobe",4f,-12f,-24f,13f,t)
                if(game.crew||game.preview)show("pet",0f,-.05f+.012f*sin(t*2),if(p==Port.REST)-.68f else -.94f,1.55f)
                if(game.rested&&!game.preview){
                    val stops=game.route
                    fun light(key:String){
                        val e=parts[key]?:return
                        now.add(key);if(key !in previous)e.enabled=true
                    }
                    for((i,id) in stops.withIndex()){
                        if(game.trailTime<i*.35f)break
                        light("Waypoint$id")
                        if(i>0){
                            val j=stops[i-1]
                            light("Trail"+min(id,j)+"_"+max(id,j))
                        }
                    }
                }
                if(game.orb&&"星笼镂金球" in game.displayed)exhibit("星笼镂金球",.57f,.08f,-1.36f,t*16)
                if(game.trip.gems>0&&"紫晶簇" in game.displayed)exhibit("紫晶簇",-.2f,-.08f,-1.22f,t*9)
                if(game.core&&"静默奇点核心" in game.displayed)exhibit("静默奇点核心",.28f,.08f,-1.3f,t*13)
                if(game.cargo>0&&"八角异星秘匣" in game.displayed)exhibit("八角异星秘匣",.66f,-.13f,-1.43f,t*15)
                if(game.trophy&&"星环冠军金杯" in game.displayed)show("Loot_RaceTrophy",-.46f,.08f,-1.3f,1.4f,t*15)
                if(game.instrument&&"黄铜浑天星仪" in game.displayed)show("Loot_BrassAstrolabe",-.28f,.04f,-1.4f,2f,t*9)
                if(game.tank){
                    show("Cabin_Aquarium",.83f,-.16f,-1.58f)
                    if(game.upgraded)show("Fish_Medusa",.74f,-.05f+.08f*sin(t*1.2f),-1.52f,1.2f,t*21)
                    for(i in 1..4)show("Shoal$i",.83f+sin(t+i)*.29f,if(game.progress>0&&elapsed<4).02f else -.07f+.04f*sin(t+i),-1.56f,1f,90f*cos(t+i))
                }
            }
        }
        finish()
    }
}

