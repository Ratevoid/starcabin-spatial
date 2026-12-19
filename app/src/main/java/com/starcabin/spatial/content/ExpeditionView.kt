package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.Expedition
import com.starcabin.spatial.model.Expedition.Port
import kotlin.math.*

internal class ExpeditionView(val game:Expedition,private val ctx:android.content.Context) {
    private fun group(name:String)=Entity().apply {setName(name);components.set(TransformComponent());enabled=false}
    val world=group("ExpeditionWorld")
    val surround=group("StarCabinSurround")
    private val preview=android.os.Build.SUPPORTED_ABIS.any{it.startsWith("x86")}
    private val sight=surround
    private val seat=group("PilotYaw").also{sight.addChild(it);it.enabled=true}
    private val cabin=group("HomeInterior").also{seat.addChild(it)}
    private var night:NightField?=null
    val home=V87Home()
    var earth:EarthV87?=null
    private var anchor:Vector3?=null
    fun release(){earth?.close();night?.close()}
    fun resetAnchor(){anchor=null}
    var lever:Entity?=null
    fun environment(eye:Vector3,angle:Float,space:Boolean,glass:Boolean){
        surround.enabled=space
        if(!space)return
        if(anchor==null)anchor=eye
        surround.place(anchor?:eye)

        cabin.enabled=glass
        val front=when(home.room){1->25f;2->90f;else->0f}
        val gaze=when(home.room){0->24f;2->14f;3->17f;else->13f}
        // Use the desktop neutral view only for the emulator. A real HMD supplies pitch.
        val pilot=active&&glass&&game.port!=Port.HOME&&game.port!=Port.REST
        sight.rotEuler(if(preview&&glass){if(pilot)8f else gaze}else 0f,(if(active)yaw else angle)*57.29578f,0f)
        seat.rotEuler(0f,-front,0f)
        cabin.place(if(pilot)Vector3(0f,-.535f,-.402f) else Vector3(0f,-.436f,-.59f))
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
    suspend fun load(load:(suspend (String,String,Entity,Boolean)->Entity?)){
        night=NightField(surround)

        earth=runCatching{EarthV87(ctx,surround)}.onFailure{android.util.Log.e("StarCabinScene","EARTH_SURFACE",it)}.getOrNull()
        val original=load("v87/home.glb","OriginalCabin",cabin,true)?:run{failed=true;return}
        home.bind(ctx,original)
        for((i,path) in listOf("console_left_avionics","console_right_avionics","prop_flight_stick","prop_throttle_lever","prop_brass_lantern","prop_vintage_radio","prop_camp_mug").withIndex()){
            val e=load("models/$path.glb",if(i==3)"Interact_Climb" else "DeskItem$i",cabin,true)?:continue
            home.addControl(e,i)
            if(i==3)lever=e
        }
        load("models/star_deep.glb","StellarDeep",surround,false)
        load("models/star_arm.glb","StellarArm",surround,false)?.scaleTo(.83f)
        load("models/star_near.glb","StellarNear",surround,false)?.scaleTo(.68f)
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
        // Publish readiness only after the saloon, companion and planets are loaded.
        for((key,asset) in mapOf("saloon" to "saloon_native","hole" to "space_blackhole_dyson","pet" to "silver","lava" to "space_lava_moon")){
            val e=load("models/$asset.glb","Voyage_$key",world,key=="pet")?:continue
            e.enabled=false;parts[key]=e
        }
        val missing=(roots+setOf("hole","pet","lava"))-parts.keys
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
    fun close(){world.enabled=false;panel.enabled=false;active=false}
    fun placePanel(eye:Vector3,angle:Float,low:Boolean=false){
        panel.enabled=true
        panel.place(Vector3(eye.x-sin(angle)*.72f,eye.y-if(low).154f else .14f,eye.z-cos(angle)*.72f))
        panel.rotEuler(-17f,angle*57.29578f,0f)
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
    fun frame(dt:Float){
        val p=game.port
        val race=p==Port.RACE&&game.flying
        val pilot=preview&&p!=Port.BAR&&p!=Port.SHOP&&p!=Port.HOME&&p!=Port.REST
        world.rotEuler((if(pilot)8f else 0f)-(if(race)game.pitch*57.29578f else 0f),(yaw+if(race)game.heading else 0f)*57.29578f,0f)
        if(lastPort!=p||lastProgress!=game.progress){elapsed=0f;lastProgress=game.progress;lastPort=p}
        elapsed+=dt;age+=dt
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
            Port.RUIN->{
                if(p==Port.RUIN)show("hole",0f,3f,-56f,1f,t*.9f)
                show("Loot_SingularityCore",0f,.06f,-2.5f,6f,t*14)
                for(i in game.progress..2){val u=i*2.0944f+t*.35f;show("Lock"+(i+1),cos(u)*.61f,sin(u)*.61f+.08f,-2.4f,1.45f)}
                show("Robotic_Arm",1.67f,-.05f,-2.05f,if(game.progress>=2)1.03f else .67f,180f)
            }
            Port.EMBER->{
                show("lava",0f,-16f,-18f,1.32f,t*.25f)
                show("Loot_AmethystGeode",0f,-.13f+game.progress*.09f,-2.7f+game.progress*.66f,2.1f,t*12)
            }
            Port.OCEAN->{
                show("OceanWorld",0f,-15f,-10f,15.2f,t*.45f)
                show("Boost_Ring",0f,-.59f,-14f+game.progress*4f,.41f)
                for(i in 1..4)show("Shoal$i",sin(t+i)*.82f,.09f*cos(t+i),-2.5f+i*.22f,3f,t*35)
            }
            Port.REST,Port.HOME->{
                show("EarthGlobe",4f,-12f,-24f,13f,t)
                if(game.crew||game.preview)show("pet",0f,-.05f+.012f*sin(t*2),if(p==Port.REST)-1.25f else -.94f,1.55f)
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
                if(game.trophy)show("Loot_RaceTrophy",-.46f,.08f,-1.3f,1.4f,t*15)
                if(game.instrument)show("Loot_BrassAstrolabe",-.28f,.04f,-1.4f,2f,t*9)
                if(game.tank){
                    show("Cabin_Aquarium",.83f,-.16f,-1.58f)
                    for(i in 1..4)show("Shoal$i",.83f+sin(t+i)*.29f,if(game.progress>0&&elapsed<4).02f else -.07f+.04f*sin(t+i),-1.56f,1f,90f*cos(t+i))
                }
            }
        }
        finish()
    }
}

