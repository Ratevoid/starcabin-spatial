package com.starcabin.spatial.content

import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.starcabin.spatial.kit.DeskSurface
import com.starcabin.spatial.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.*

internal object TidePanel {
    val openChart=MutableStateFlow(0)
    val hud = MutableStateFlow(TideHud())
    var action: ((String)->Unit)?=null
}

private fun V.xyz()=Vector3(x,y,z)
private fun Vector3.vec()=V(x,y,z)

/** The chart activates only after the navigation core seats in the projector. */
internal class TideScene(
    private val stage:(Vector3)->Vector3, private val deck:Entity, private val hull:Entity,
    private val star:TextureResource?, contactMask:TextureResource?, private val softLight:TextureResource?, private val interact:(Entity,Float)->Unit,
    private val feedback:(Boolean)->Unit
) {
    private val contact=contactMask?.let{DeskContact(deck,it,softLight)}
    private val bodies=mutableMapOf<Piece,Entity>()
    private val dynamics=DeskDynamics(::signal)
    private val lining=arrayOfNulls<Entity>(2)
    private var liningSide=-1
    // Low, warm light from the projector, in the same local frame as the deck.
    private val projectionLight=PointLightComponent(Color4(1f,.602f,.276f,1f),0f,.524f)
    private var projectionLevel=-1f
    private val projectorSource=Entity().apply {
        components.set(TransformComponent());components.set(projectionLight)
        setName("OrreryLamphouse");deck.addChild(this);place(Vector3(.002f,.098f,-.205f))
    }
    private val light=PointLightComponent(Color4(.28f,.8f,1f,1f),0f,.56f)
    private val beacon=Entity().apply {
        components.set(TransformComponent());components.set(light);setName("Starlight")
        deck.addChild(this)
    }
    private var oldZone=""
    private var globe:Entity?=null
    private var trace=-2f
    private val sheet=MeshResource.createWithMeshModel(
        MeshModel(positions=listOf(Vector3(-.5f,-.5f,0f),Vector3(.5f,-.5f,0f),
            Vector3(.5f,.5f,0f),Vector3(-.5f,.5f,0f)),
            triangleIndices=listOf(0,1,2,0,2,3),
            uv0=listOf(Vector2(0f,1f),Vector2(1f,1f),Vector2(1f,0f),Vector2(0f,0f))),
        BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(.5f,.5f,.005f)), "LampDiffusion")
    private fun glow(root:Entity,color:Color4,profile:TextureResource?=star):Entity {
        val material=UnlitMaterial.create(BlendingMode.ADD).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setDepthTest(true);setDepthWrite(false)
            profile?.let { setBaseColorTexture(it) }
            setBaseColor(color);setApplyToneMapping(false)
        }
        return ModelEntity(sheet,material).apply { enabled=false;setName("LightBloom");root.addChild(this) }
    }
    private val blue=glow(deck,Color4(.14f,.67f,1f,.77f))
    private val amber=glow(deck,Color4(.89f,.519f,.186f,.51f),softLight?:star)
    private val fire=glow(deck,Color4(1f,.543f,.164f,.84f),softLight?:star)
    private val glints=List(20){glow(deck,if(it%4==0) Color4(1f,.66f,.28f,.94f) else Color4(.44f,.83f,1f,.95f))}
    private val filaments=mutableListOf<Entity>()
    // Virtual images, behind the actual central pressure pane. The two eyes
    // and the head see the displaced images without a screen-space overlay.
    private val warmImage=glow(hull,Color4(.192f,.099f,.031f,.18f),softLight?:star)
    private val chartImage=glow(hull,Color4(.122f,.079f,.032f,.16f),softLight?:star)
    private fun reflection(sprite:Entity,source:V,radius:Float){
        val eye=pilot
        if(eye==null || radius<=0f){sprite.enabled=false;return}
        // Plane obtained from the inner face in glazing19.py, in hull space.
        val n=V(0f,-.105517f,.994417f)
        fun distance(p:V)=(p.y-.377616f)*n.y+(p.z+.981552f)*n.z-.0115f
        val d=distance(source);val view=distance(eye)
        if(d<.03f || view<.025f){sprite.enabled=false;return}
        val image=source-n*(2f*d)
        val ray=eye+(image-eye)*(view/(view+d))
        val edge=min(.329f-abs(ray.x),min(ray.y-.198f,.552f-ray.y))
        sprite.lightAt(image,radius*(edge/.063f).coerceIn(0f,1f))
    }
    private val hover=glow(deck,Color4(1f,.72f,.34f,.76f))
    private val boundAction:(String)->Unit={ name->tap(name) }
    private fun signal(key:String) {
        Log.i("StarCabinTide","TIDE_$key visit=${dynamics.visit}")
        when {
            key=="CHART" -> {
                val s=StarCabinStore.state.value
                if(s.mode==CabinMode.MR_DESK) {
                    if(!s.roomSky) StarCabinStore.toggleRoomSky()
                } else if (s.explorationMode==ExplorationMode.IN_COCKPIT) {
                    TidePanel.openChart.value++
                }
                feedback(true)
            }
            key.startsWith("GRIP") || key.startsWith("INSPECT") || key=="SELECT" -> feedback(false)
        }
    }
    init {
        TidePanel.action=boundAction
    }
    fun dispose() { if(TidePanel.action===boundAction) {TidePanel.action=null;TidePanel.hud.value=TideHud()} }
    fun bind(kit:Entity?,lamp:Entity?,radio:Entity?,relics:Map<DeskRelic,Entity>) {
        fun scan(node:Entity) {
            when(node.getName()){
                "Interact_Mug" -> {bodies[dynamics.mug]=node;interact(node,.062f)}
                "CupLining0","CupLining1" -> {
                    val side=if(node.getName()=="CupLining0")0 else 1
                    lining[side]=node
                    node.enabled=false
                }
                "Coaster" -> {bodies[dynamics.mat]=node;node.setName("Interact_Coaster");interact(node,.044f)}
                "Field_notes" -> {bodies[dynamics.log]=node;node.setName("Interact_Notes");interact(node,.056f)}
                "Chart_leaf" -> {bodies[dynamics.manual]=node;node.setName("Interact_Manual");interact(node,.056f)}
            }
            node.getChildren().forEach(::scan)
        }
        kit?.let(::scan)
        lamp?.let { bodies[dynamics.lamp]=it }
        radio?.let { bodies[dynamics.radio]=it }
        bindRelics(relics)
    }
    fun bindRelics(relics:Map<DeskRelic,Entity>) {
        relics.filterKeys { it.surfaceKind==SurfaceKind.TABLE }.forEach{ (k,entity)->
            val capsule=k==DeskRelic.TIME_CAPSULE
            val p=Piece("Relic_${k.name}",k.shortZh,V(k.deskX,k.deskY,k.deskZ),
                if(capsule) .062f else .054f,if(capsule) .031f else .058f,k.defaultYaw,if(capsule)88f else 0f)
            dynamics.items+=p;bodies[p]=entity
        }
        Log.i("StarCabinTide","TIDE_PARTS ${bodies.keys.map{it.id}}")
    }
    fun addSeed(entity:Entity) {
        globe=entity;interact(entity,.215f);entity.enabled=false
    }
    var homeBridge=false
    fun bulbs(points:List<Vector3>) {
        for (point in points) {
            filaments+=glow(hull,Color4(1f,.601f,.293f,.55f),softLight?:star).apply{place(point);scaleVec(.138f,.138f,1f)}
        }
    }
    val occupied get()=dynamics.occupied
    val handling get()=occupied || dynamics.visit==ChartStage.INSERTING
    fun tap(name:String):Boolean {
        if(StarCabinStore.busy) return true
        val id=name.removePrefix("Interact_")
        if(id=="ResetDesk") { dynamics.resetInteraction();dynamics.items.forEach{it.reset()};return true }
        return dynamics.tap(id)
    }
    fun drag(name:String,dx:Float,dy:Float,dz:Float):Boolean {
        val id=name.removePrefix("Interact_")
        if (id=="Radio" && !occupied) return false
        return dynamics.drag(id,V(dx,dy,dz))
    }
    private var origin=V()
    private var heading=0f
    private var ca=1f
    private var sa=0f
    private var pilot:V?=null
    fun frame(desk:DeskSurface,yaw:Float,eye:Vector3?) {
        origin=desk.center.vec()
        pilot=eye?.let{stage(it).vec()-origin}
        heading=yaw
        ca=cos(yaw*.01745329252f);sa=sin(yaw*.01745329252f)
    }
    // Called after dynamics, never drive physics from an adjusted avatar pose.
    fun heldPiece(side:Int)=dynamics.items.firstOrNull{it.live && it.side==side}
    fun mugFrame(side:Int):CupHandle.Frame? {
        val mug=dynamics.mug
        if(mug.side!=side || !mug.live)return null
        return CupHandle.frame(mug,origin,heading)
    }
    fun grip(side:Int,world:Vector3?,amount:Float,joints:List<Vector3?>?,away:Boolean):Grip? {

        fun valid(p:Vector3?)=p!=null && p.x.isFinite() && p.y.isFinite() && p.z.isFinite() && abs(p.x)+abs(p.y)+abs(p.z)>.01f
        fun local(p:Vector3?):V? {
            if(!valid(p)) return null
            val q=stage(p!!).vec()
            if(away) return q
            val v=q-origin
            return V(v.x*ca-v.z*sa,v.y,v.x*sa+v.z*ca)
        }
        // Some providers keep the previous joint array while reporting a zero pinch pose.
        if (world!=null && !valid(world)) return null
        val palm=local(joints?.getOrNull(12))
        val pos=local(world)?:if(amount<=.32f) palm else null
        if(pos==null || pos.length()>3f) return null
        val index=local(joints?.getOrNull(7));val pinky=local(joints?.getOrNull(22))
        val u=if(index!=null && pinky!=null) (index-pinky)*(if(side==0) 1f else -1f) else V(x=1f)
        val thumb=local(joints?.getOrNull(5));val tip=local(joints?.getOrNull(10))
        val contact=if(amount>.36f && thumb!=null && tip!=null && (thumb-tip).length()<.065f)
            (thumb+tip)*.5f else pos
        return Grip(contact,amount,atan2(u.y,u.x)*57.296f,atan2(-u.z,u.x)*57.296f,palm,local(joints?.getOrNull(1)))
    }
    private fun Entity.lightAt(p:V,size:Float) {
        enabled=size>.0005f && star!=null
        if(selfEnabled){place(p.xyz());scaleVec(size,size,1f)}
    }
    fun tick(dt:Float,st:CabinState,desk:DeskSurface,left:Grip?,right:Grip?,prize:Entity?,lampLight:Entity?,jarLight:Entity?) {
        val home=st.mode==CabinMode.MR_DESK
        val atDesk=(home || st.explorationMode==ExplorationMode.IN_COCKPIT && !st.exteriorView) && !st.transmitting && !st.hauling
        val uncovered=atDesk && (!home || st.cargo==Cargo.FREE)
        val d=dynamics
        // Unstreamed props cannot intercept a gesture.
        d.lamp.live=bodies.containsKey(d.lamp)
        d.radio.live=bodies.containsKey(d.radio)
        d.mug.live=bodies.containsKey(d.mug)
        d.log.live=bodies.containsKey(d.log)
        d.manual.live=bodies.containsKey(d.manual)
        d.mat.live=bodies.containsKey(d.mat)
        val zone=when {prize!=null->"Shelf";uncovered->if(home)"Home" else "Cabin";else->"Away"}
        if(oldZone!=zone || StarCabinStore.busy) {
            d.resetInteraction();d.shelf.reset()
            if (oldZone!=zone && d.visit!=ChartStage.READY) d.newSignal()
            oldZone=zone
        }
        d.inRingCabin = !home && atDesk && st.sector == SectorId.SATURN_RINGS
        d.halfWidth=desk.width.coerceIn(.95f,1.45f)*.5f
        d.halfDepth=desk.depth.coerceIn(.55f,.85f)*.5f
        d.shelf.live=prize!=null
        d.seed.live=uncovered && (d.visit==ChartStage.READY || d.visit==ChartStage.INSERTING)
        bodies.forEach{(a,e)->a.live=atDesk && e.selfEnabled && (uncovered || !a.id.startsWith("Relic"))}
        val allow=!StarCabinStore.busy && (atDesk || prize!=null)
        d.tick(dt,left.takeIf{allow},right.takeIf{allow},uncovered)
        if (android.os.Build.HARDWARE=="ranchu" && allow && d.clock-trace>.52f && (left!=null || right!=null)) {
            trace=d.clock
            Log.i("StarCabinTide","TIDE_TRACK $zone l=${left?.pos} r=${right?.pos} pinch=${right?.amount} palm=${right?.palm} held=${d.held?.id}")
        }
        val t=d.clock
        bodies.forEach{(a,e)->if(a.live) {
            e.place(a.p.xyz())
            val extra=when {
                a.side>=0 -> 0f
                a.id=="Relic_STATION_HOLO" -> 14f*t
                a.id=="Relic_MINI_PHONOGRAPH" && st.phonographPlaying -> 12f*sin(t*2f)
                else -> 0f
            }
            if(a===d.mug || a.paper) {
                val q=CupHandle.orientation(a)
                e.tf()?.setQuaternion(Quat(q.x,q.y,q.z,q.w))
            } else e.rotEuler(a.tilt,a.yaw+extra,a.roll0+a.roll)
            if(a.id=="Relic_STAR_CRYSTAL_JAR") jarLight?.place((a.center+V(y=.036f)).xyz())
        }}
        val closed=if(atDesk && d.mug.live && d.mug.age>.128f && d.mug.side in 0..1)d.mug.side else -1
        if(closed!=liningSide) {
            for(i in 0..1)lining[i]?.enabled=i==closed
            liningSide=closed
            if(closed>=0) Log.i("StarCabinTide","HANDLE_CONTACT side=$closed attached=${lining[closed]!=null}")
        }
        val level=if(!uncovered || home)0f else if(d.visit==ChartStage.INSERTING)48f else 30f
        if(level!=projectionLevel){projectionLight.intensity=level;projectionLevel=level}
        contact?.tick(d,bodies.keys,atDesk,uncovered,st.lanternLit)
        prize?.apply {place(d.shelf.p.xyz());rotEuler(d.shelf.tilt,d.shelf.yaw,d.shelf.roll)}
        lampLight?.place((d.lamp.p+V(0f,.122f,.019f)).xyz())
        fire.lightAt(d.lamp.p+V(0f,.096f,.05f),if(atDesk && bodies.containsKey(d.lamp) && st.lanternLit) .196f+.0025f*sin(t*3.1f) else 0f)
        filaments.forEach{ it.enabled=atDesk && !home && !homeBridge && st.edisonLit }
        val glass=atDesk && !home && !st.exteriorView
        reflection(warmImage,d.lamp.p+V(0f,.108f,.015f),
            if(glass && st.lanternLit && d.lamp.live).138f else 0f)
        reflection(chartImage,d.focus,if(glass && level>0f).204f else 0f)
        val target=d.held?:d.hover
        val look=target?.takeIf{!it.floating && it.live && it!==d.mug}
        hover.lightAt(look?.center?.plus(V(z=look.radius))?:V(),if(look!=null) .067f else 0f)
        val inserting=d.visit==ChartStage.INSERTING
        val close=d.ready && d.seed.side>=0
        amber.lightAt(d.focus+V(z=.065f),if(!uncovered) 0f else if(inserting || close) .38f else .299f)
        val plotted=d.visit==ChartStage.PLOTTED
        val pulse=if(plotted) exp(-d.age*2.5f) else 0f
        globe?.apply {
            enabled=d.seed.live;place(d.seed.p.xyz());rotEuler(11f+d.seed.tilt,d.seed.yaw,d.seed.roll-17f)
            scaleTo(.185f*if(inserting) (1f-d.age*1.35f).coerceAtLeast(.005f) else 1f)
        }
        val source=if(plotted) d.focus else d.seed.p
        beacon.enabled=uncovered
        light.intensity=if(uncovered) .82f+pulse*5f+if(d.seed.side>=0) 1.55f else 0f else 0f
        beacon.place((source+V(y=.017f,z=.023f)).xyz())
        blue.lightAt(source+V(z=.015f),if(uncovered) .147f+.019f*sin(t*2f)+.28f*pulse else 0f)
        glints.forEachIndexed{i,e->
            val a=i*2.39996f+t*.75f
            val f=(i/20f+t*.31f)%1f
            val size=.013f+.013f*sin(f*3.14159f)
            val p=when {
                pulse>.04f -> {
                    val r=.018f+.205f*(1f-pulse)
                    source+V(cos(a)*r,sin(a)*r,.05f*cos(a*3f))
                }
                d.seed.side>=0 || d.selected -> source+(d.focus-source)*f+
                    V(.016f*cos(a),.035f*sin(f*3.14159f)+.015f*sin(a),0f)
                else -> source+V(.048f*cos(a),.105f*(f-.5f),.035f*sin(a))
            }
            e.lightAt(p,if(!uncovered || plotted && pulse<=.04f || d.seed.side<0 && !d.selected && !inserting && i>4) 0f else size*(.51f+.46f*sin(f*3.14159f)))
        }
        val tip=when {
            target?.paper==true -> if(target.side>=0)"翻腕查看背面，松指放下" else "用拇指和食指捏住纸边"
            target==d.shelf -> "翻腕细看，松手送回展台"
            target!=null && !target.floating -> if(d.occupied)"翻腕查看，松手放下" else "捏住拿起"
            d.selected -> "轻点中央星象仪"
            close -> "现在松手"
            d.seed.side>=0 -> "沿星光送到金色星球"
            d.visit==ChartStage.READY -> "捏住蓝色星核"
            inserting -> "正在校准轨道"
            home && st.roomSky -> "抬起左腕可收回银河"
            home -> "取回星核可再次投影"
            else -> "左窗选择下一站"
        }
        TidePanel.hud.value=TideHud(d.visit,target?.title.orEmpty(),tip,d.selected)
    }
}
