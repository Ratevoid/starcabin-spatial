package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Vector3
import com.starcabin.spatial.model.Expedition
import com.starcabin.spatial.model.Expedition.Port
import kotlin.math.*

internal class ExpeditionView(val game:Expedition) {
    private fun group(name:String)=Entity().apply {setName(name);components.set(TransformComponent());enabled=false}
    val world=group("ExpeditionWorld")
    val surround=group("StarCabinSurround")
    private val cabin=group("HomeInterior").also{surround.addChild(it)}
    private var night:NightField?=null
    private var window:Entity?=null
    fun environment(eye:Vector3,angle:Float,space:Boolean,glass:Boolean){
        surround.enabled=space
        if(!space)return
        surround.place(eye)
        surround.rotEuler(0f,(if(active)yaw else angle)*57.29578f,0f)
        cabin.enabled=glass
        cabin.place(Vector3(0f,-.58f,-.36f))
    }
    val panel=group("ExpeditionPanel")
    private val parts=mutableMapOf<String,Entity>()
    private var previous=mutableSetOf<String>()
    private var now=mutableSetOf<String>()
    var ready=false
    var failed=false
    var active=false
    private var age=0f
    private var yaw=0f
    private var lastPort:Port?=null
    private var lastProgress=-1
    private var elapsed=0f
    suspend fun load(load:(suspend (String,String,Entity,Boolean)->Entity?)){
        night=NightField(surround)
        load("models/star_deep.glb","StellarDeep",surround,false)
        window=load("models/wake_room.glb","OriginalCabin",cabin,true)?.apply{
            fun fit(e:Entity){
                when(e.getName()){
                    "PlasterL","PlasterR","Curtain","House","SoftCushions"->e.enabled=false
                    "Recess"->e.place(Vector3(0f,0f,-1.56f))
                    "FloorLamp"->e.place(Vector3(-.52f,0f,.54f))
                }
                e.getChildren().forEach(::fit)
            }
            fit(this)
        }
        load("models/star_arm.glb","StellarArm",surround,false)?.scaleTo(.83f)
        load("models/star_near.glb","StellarNear",surround,false)?.scaleTo(.68f)
        load("models/console_left_avionics.glb","PortConsole",cabin,true)?.place(Vector3(-.416f,0f,.122f))
        load("models/console_right_avionics.glb","StarboardConsole",cabin,true)?.place(Vector3(.416f,0f,.122f))
        load("models/prop_flight_stick.glb","PilotControls",cabin,true)?.place(Vector3(.416f,.039f,.174f))
        load("models/prop_throttle_lever.glb","PowerLever",cabin,true)?.place(Vector3(-.465f,.019f,.184f))
        load("models/prop_brass_lantern.glb","BrassLight",cabin,true)?.place(Vector3(.224f,0f,-.184f))
        load("models/prop_vintage_radio.glb","FlightRadio",cabin,true)?.place(Vector3(-.265f,0f,-.223f))
        val kit=load("models/expedition.glb","ExpeditionKit",world,true)?:run{failed=true;return}
        fun scan(e:Entity){
            val name=e.getName()
            if(name in roots){parts[name]=e;e.enabled=false}
            else e.getChildren().forEach(::scan)
        }
        scan(kit)
        ready=parts.containsKey("Bar_Interior_Kit")&&parts.containsKey("Boost_Ring")
        android.util.Log.i("StarCabinScene","EXPEDITION_KIT ready=$ready models="+parts.size)
        for((key,asset) in mapOf("saloon" to "saloon_native","hole" to "space_blackhole_dyson","pet" to "silver","lava" to "space_lava_moon")){
            val e=load("models/$asset.glb","Voyage_$key",world,key=="pet")?:continue
            e.enabled=false;parts[key]=e
        }
        val missing=(roots+setOf("hole","pet","lava"))-parts.keys
        if(missing.isNotEmpty()){android.util.Log.e("StarCabin","Expedition missing $missing");failed=true}
        ready=parts.containsKey("Bar_Interior_Kit")&&parts.containsKey("Boost_Ring")
    }
    private val roots=("Alien_AeroCrest Alien_Basalt Alien_BoneVane Alien_Methane Bar_Interior_Kit Boost_Ring Cabin_Aquarium Drink_Cocktail Drink_Latte Fish_Dart Fish_Medusa Loot_AmethystGeode Loot_BrassAstrolabe Loot_FiligreeOrb Loot_RaceTrophy Loot_RelicCapsule Loot_SingularityCore Prop_FishFoodTin Racer_Crimson Racer_Manta Robotic_Arm Scrap_ContainerHalfL Scrap_ContainerHalfR Scrap_Satellite Warehouse_Alcove Warehouse_Door Gate1 Gate2 Gate3 Gate4 Gate5 Gate6 Gate7 BlueWing Lock1 Lock2 Lock3 Shoal1 Shoal2 Shoal3 Shoal4 EarthGlobe CloudLayer OceanWorld").split(" ").toSet()
    fun open(eye:Vector3,angle:Float){
        yaw=angle
        world.place(eye);world.rotEuler(0f,yaw*57.29578f,0f)
        active=true;lastPort=null;world.enabled=true
    }
    fun close(){world.enabled=false;panel.enabled=false;active=false}
    fun placePanel(eye:Vector3,angle:Float,low:Boolean=false){
        panel.enabled=true
        panel.place(Vector3(eye.x-sin(angle)*1.06f,eye.y-if(low).46f else .34f,eye.z-cos(angle)*1.06f))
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
                val xs=floatArrayOf(-1.65f,-.56f,.56f,1.65f)
                val shift=if(index<0)0f else -xs[index]
                val z=if(index<0)-2.65f else -1.68f
                if("saloon" in parts)show("saloon",shift,-1.62f,z-.75f) else show("Bar_Interior_Kit",shift,-1.49f,z+2f)
                for(i in people.indices){
                    val x=xs[i]+shift
                    val bob=if(index==i&&game.talking).018f*sin(12*t) else .006f*sin(t*2+i)
                    show(models[i],x,-1.62f+bob,z,if(i==1)1.13f else 1f,-atan2(x,-z)*57f+3*sin(t+i))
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
                        if(dz>85f||p==Port.DARK&&i>game.progress)continue
                        show(if(i==0)"Boost_Ring" else "Gate$i",g.x-game.x,g.y-game.y,-dz,g.radius/10)
                    }
                    if(p==Port.DARK){
                        val g=game.gates[game.progress]
                        show("pet",((g.x-game.x)*.042f).coerceIn(-.5f,.5f),((g.y-game.y)*.04f).coerceIn(-.12f,.44f)+.04f*sin(3*t),-1.24f,1.15f,180f)
                    }else{
                        show("lava",65f,-62f,-145f,4f,t)
                        game.opponents.forEachIndexed{i,seconds->
                            val lead=game.clock*game.gates.last().z/seconds-game.z
                            show(listOf("Racer_Crimson","BlueWing","Racer_Manta")[i],(i-1)*8f-game.x,if(i==1)3.5f else -1.7f,-6f-lead,.52f)
                        }
                    }
                }else show(if(game.rank<=2)"Loot_RaceTrophy" else "Racer_Manta",0f,.04f,-1.42f,if(game.rank<=2)2.6f else .09f,t*18)
            }
            Port.SCRAP->{
                if(game.progress==0)show("Scrap_Satellite",.5f,.28f,-3.8f,1f,t*8)
                else for(side in listOf(-1,1))show(if(side<0)"Scrap_ContainerHalfL" else "Scrap_ContainerHalfR",side*(1.15f+if(game.progress==2)a else 0f),.2f,-5f,1f)
                if(game.progress==2)show("Loot_RelicCapsule",0f,0f,-3.5f+2.3f*a,2f,age*22)
            }
            Port.ANCHOR,Port.RUIN->{
                show("hole",0f,3f,-56f,1f,t*.9f)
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

