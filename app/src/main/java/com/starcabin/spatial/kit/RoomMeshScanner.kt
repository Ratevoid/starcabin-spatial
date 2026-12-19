package com.starcabin.spatial.kit

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import com.starcabin.spatial.model.*
import kotlinx.coroutines.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

private const val TAG = "StarCabinRoomMesh"
private fun Vector3.v()=V(x,y,z)
private fun V.xyz()=Vector3(x,y,z)

/**
 * World-locked projected light on a snapshot of a room. No room geometry is saved.
 * The scanner continues to track while closed. Reopening samples the latest mesh.
 * Do not parent the projection to the re-centred ship or to a moving hand.
 */
class RoomMeshScanner(
    private val root:Entity,
    private val scope:CoroutineScope,
    private val onMeshCountChanged:(Int)->Unit={}
) {
    private val scanned=ConcurrentHashMap<UUID,MeshAnchor>()
    private val removals=AtomicLong()
    private val revision=AtomicLong()
    private var gateJob:Job?=null
    private var published=-1L
    private var gateAt=0L
    private var gateRemoval=-1L
    private var map:GateRoom?=null
    internal val refreshingGateMap get()=started && map!=null && published!=revision.get() && scanned.isNotEmpty()
    internal val gateRoom:GateRoom? get()=map?.takeIf {
        started && gateRemoval==removals.get() &&
            (published==revision.get() || SystemClock.elapsedRealtime()-gateAt<1100)
    }

    // Independent of decorative lighting and its polygon/visibility filters.
    internal fun refreshMap(now:Long,eye:Vector3?){
        if(!started||eye==null||gateJob?.isActive==true||now-gateAt<320L)return
        val stamp=revision.get()
        if(stamp==published)return
        val removed=removals.get()
        val origin=eye.v()
        val anchors=scanned.values.toList()
        gateJob=scope.launch {
            val result=withContext(Dispatchers.Default){
                runCatching {
                    val out=GateRoom(origin)
                    for(a in anchors){
                        ensureActive()
                        val t=a.transform
                        val q=t.quaternion;val offset=t.position.v();val scale=t.scale
                        val points=a.vertices.map { v->
                            offset+q.rotateVector(Vector3(v.x*scale.x,v.y*scale.y,v.z*scale.z)).v()
                        }
                        val types=a.semantics
                        fun floorAt(i:Int)=(if(types.size==1)types[0] else types.getOrNull(i))?.name=="FLOOR"
                        val ids=a.indices
                        for(i in 0 until ids.size-2 step 3){
                            val x=ids[i];val y=ids[i+1];val z=ids[i+2]
                            out.face(points[x],points[y],points[z],floorAt(x)&&floorAt(y)&&floorAt(z))
                        }
                    }
                    out.takeIf { it.ready }
                }.onFailure{if(it !is CancellationException)Log.w(TAG,"Door scan rejected",it)}.getOrNull()
            }
            if(started && removed==removals.get()){
                if((map==null)!=(result==null) || (map==null && anchors.isNotEmpty()))Log.i(TAG,"GATE_MAP ready=${result!=null} anchors=${anchors.size}")
                map=result;gateRemoval=removed;published=stamp
            }
            gateAt=SystemClock.elapsedRealtime()
        }
    }

    private var subscription: com.pico.spatial.core.lifecycle.Cancellable?=null
    @Volatile private var started=false
    private val wave=RoomWave()
    private class Slice(val band:Int,val layer:Layer,val mat:Material,val mesh:MeshResource,val node:ModelEntity) {
        var level=-1f
    }
    private val pieces=mutableListOf<Slice>()
    private var busy:Job?=null
    private var originAtBake:V?=null
    private var headingAtBake=0f
    private var bakedAt=0L
    private var maxBand=0
    private var previous=0L
    private var displayed=false
    private var generation=0
    private var bakedCount=0
    private var seenRemoval=0L
    private var waitStart=0L
    private var failed=false
    val strength get()=wave.amount
    fun attach(){ root.enabled=false }
    fun start() {
        if(started)return
        started=true
        subscription=runCatching {
            MeshTrackingManager.subscribeAnchorUpdate { update ->
                if(started) {
                    val anchor=update.anchor
                    if(update.event==AnchorUpdate.Event.REMOVED) {
                        if(scanned.remove(anchor.anchorUUID)!=null) removals.incrementAndGet()
                    } else scanned[anchor.anchorUUID]=anchor
                    revision.incrementAndGet()
                    onMeshCountChanged(scanned.size)
                }
            }
        }.onFailure{Log.w(TAG,"Mesh subscription unavailable",it)}.getOrNull()
        runCatching { MeshTrackingManager.start() }.onFailure{Log.w(TAG,"Room scan unavailable",it)}
        scope.launch {
            if(MeshTrackingManager.state==TrackingState.RUNNING) {
                runCatching{MeshTrackingManager.loadAllAnchors()}.onSuccess { all ->
                    if(started) {
                        for(a in all) scanned.putIfAbsent(a.anchorUUID,a)
                        revision.incrementAndGet()
                        onMeshCountChanged(scanned.size)
                        Log.i(TAG,"MESH_SOURCE anchors=${scanned.size}")
                    }
                }
            }
        }
    }
    fun meshCount()=scanned.size
    private fun project(anchors:List<MeshAnchor>,eye:V,yaw:Float,source:V,trim:Boolean,fx:Float,fy:Float):RoomProjection {
        val result=RoomProjection(eye,yaw,source,trim,fx,fy)
        val labels=hashMapOf<String,Int>()
        var dropped=0
        // Large surfaces first, stable order when the tracking service reissues anchors.
        val ordered=anchors.sortedWith(compareByDescending<MeshAnchor>{ a->
            runCatching { val m=a.boundingBoxSize; m.x*m.y+m.z*(m.x+m.y) }.getOrDefault(0f)
        }.thenBy{it.anchorUUID})
        var processed=0
        for(a in ordered) {
            if(!started || result.full) break
            processed++
            runCatching {
                val t=a.transform
                val rot=t.quaternion
                val origin=t.position.v()
                val scale=t.scale
                val vertices=a.vertices.map { v ->
                    val p=if(scale.x==1f && scale.y==1f && scale.z==1f)v else Vector3(v.x*scale.x,v.y*scale.y,v.z*scale.z)
                    origin+rot.rotateVector(p).v()
                }
                val idx=a.indices
                val types=a.semantics
                fun label(i:Int) = (if(types.size==1) types[0] else types.getOrNull(i))?.name?:"UNKNOWN"
                for(i in 0 until idx.size-2 step 3) {
                    val x=idx[i];val y=idx[i+1];val z=idx[i+2]
                    if(x !in vertices.indices || y !in vertices.indices || z !in vertices.indices) continue
                    val p=label(x);val q=label(y);val r=label(z)
                    if(exclude(p)||exclude(q)||exclude(r))continue
                    val group=if(p==q || p==r) p else if(q==r) q else "UNKNOWN"
                    labels[group]=(labels[group]?:0)+1
                    result.face(vertices[x],vertices[y],vertices[z],group)
                    if(result.full)break
                }
            }.onFailure { if(dropped++==0)Log.w(TAG,"Mesh patch omitted",it) }
        }
        Log.i(TAG,"ROOM_GEOMETRY anchors=${anchors.size} used=$processed rejected=$dropped labels=$labels triangles=${result.triangles}")
        result.fitHull()
        return result
    }
    private fun exclude(s:String)=s=="DOOR" || s=="OPENING" || s=="HUMAN" || s=="STAIRWAY" || s=="PLANT" || s=="LAMP"
    var reflections:Entity?=null
    private data class Tile(val color:TextureResource,val normal:TextureResource?=null,val lamps:TextureResource?=null)
    private fun tile(layer:Layer,trim:Boolean):Tile {
        fun load(id:String)=TextureResource.load("textures/$id.jpg",LoadType.FROM_ASSETS)
        if(!trim)return Tile(load(if(layer==Layer.DECK)"orbital_deck" else "orbital_wall"))
        val stem=when(layer){
            Layer.LAND->"cab_quilt"
            Layer.DECK->"cab_walnut"
            Layer.VAULT->"cab_vault"
            Layer.STARBOARD->"cab_wall"
            Layer.PORT,Layer.WALL->"cab_port"
            Layer.AFT->"cab_aft"
            Layer.FLOOR->"cab_deck"
            else->"cab_case"
        }
        if(layer==Layer.CASEWORK)return Tile(load("cab_case"),load("cab_case_n"))
        val authored=layer!=Layer.DECK && layer!=Layer.FLOOR && layer!=Layer.LAND
        val base=if(authored)TextureResource.load("textures/$stem.png",LoadType.FROM_ASSETS)
            else load(if(layer==Layer.DECK)"walnut_desk" else stem)
        return Tile(base,load(stem+"_n"),if(authored)load(stem+"_e") else null)
    }
    private fun surface(points:List<Mapped>,eye:V,trim:Boolean):MeshModel {
        val positions=points.map{it.p.xyz()}
        val uv=points.map{Vector2(it.u,it.v)}
        if(!trim)return MeshModel(positions=positions,triangleIndices=points.indices.toList(),uv0=uv)
        val normals=ArrayList<Vector3>(points.size)
        val tangents=ArrayList<Vector4>(points.size)
        val indices=ArrayList<Int>(points.size)
        for(i in points.indices step 3){
            val basis=CabinSurface.basis(points[i],points[i+1],points[i+2],eye)
            val n=basis.normal.xyz()
            val t=basis.tangent.let{Vector4(it.x,it.y,it.z,basis.sign)}
            repeat(3){normals.add(n);tangents.add(t)}
            indices.add(i);indices.add(if(basis.flip)i+2 else i+1);indices.add(if(basis.flip)i+1 else i+2)
        }
        return MeshModel(positions=positions,triangleIndices=indices,normals=normals,tangents=tangents,uv0=uv)
    }
    private fun make(key:Patch,points:List<Mapped>,map:Tile,order:Int,meshModel:MeshModel):Slice {
        val lo=V(points.minOf{it.p.x},points.minOf{it.p.y},points.minOf{it.p.z})
        val hi=V(points.maxOf{it.p.x},points.maxOf{it.p.y},points.maxOf{it.p.z})
        val bounds=BoundingBox(center=((hi+lo)*.5f).xyz(),halfExtent=((hi-lo)*.5f+V(.01f,.01f,.01f)).xyz())
        val mesh=MeshResource.createWithMeshModel(meshModel,bounds,"LightOnRoom${generation}_$order")
        val mat:Material=if(map.normal!=null)PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            setDepthTest(true)
            setBaseColorTexture(map.color)
            setNormalTexture(map.normal)
            setNormalScale(if(map.lamps!=null)1f else if(key.layer==Layer.LAND).84f else .54f)
            setMetallic(when(key.layer){Layer.DECK,Layer.LAND->.04f;Layer.FLOOR->.34f;else->.59f})
            setRoughness(when(key.layer){Layer.DECK->.29f;Layer.LAND->.64f;Layer.FLOOR->.58f;else->.37f})
            map.lamps?.let { setEmissiveTexture(it);setEmissiveColor(Color4(0f,0f,0f,1f)) }
            setBaseColor(Color4(1f,1f,1f,0f))
        } else UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            setDepthTest(true)
            setApplyToneMapping(false)
            setBaseColorTexture(map.color)
            setBaseColor(Color4(1f,1f,1f,0f))
        }
        val node=ModelEntity(mesh,mat).apply {
            if(map.normal!=null)reflections?.let{components.set(ImageBasedLightReceiverComponent(it))}
            setName("Starlight_${key.layer}_${key.band}")
            enabled=false
            root.addChild(this)
        }
        return Slice(key.band,key.layer,mat,mesh,node)
    }
    private fun clear() {
        generation++
        busy?.cancel()
        busy=null
        root.enabled=false
        pieces.forEach {
            it.node.destroy(true)
            it.mesh.close()
            it.mat.close()
        }
        pieces.clear()
        displayed=false
        wave.reset()
    }
    private var frameX=1f
    private var frameY=1f
    fun fitGlass(x:Float,y:Float){
        if(frameX==x && frameY==y)return
        frameX=x;frameY=y
        if(bridgeTrim) clear()
    }
    private var bridgeTrim=false
    private var sourceAtBake=V()
    private var lampsOn=true
    private fun prepare(eye:V,yaw:Float,source:V) {
        val trim=bridgeTrim
        val fx=frameX;val fy=frameY
        val version=++generation
        originAtBake=eye
        sourceAtBake=source
        headingAtBake=yaw
        val snapshot=scanned.values.toList()
        bakedCount=snapshot.size
        seenRemoval=removals.get()
        busy=scope.launch {
            try {
                val result=withContext(Dispatchers.Default){project(snapshot,eye,yaw,source,trim,fx,fy)}
                if(version!=generation || !started)return@launch
                if(trim && result.slices.isEmpty()){displayed=true;return@launch}
                if(result.slices.isEmpty())error("No usable room triangles")
                // The ECS closes local texture handles with their owning materials.
                // Every new mesh generation must acquire fresh handles.
                val tiles=mutableMapOf<Layer,Tile>()
                maxBand=result.slices.keys.maxOf{it.band}
                for((key,group) in result.slices) {
                    for(points in group.chunked(54000)) {
                        ensureActive()
                        val geometry=withContext(Dispatchers.Default){surface(points,eye,trim)}
                        if(version!=generation || !started)return@launch
                        pieces+=make(key,points,tiles.getOrPut(key.layer){tile(key.layer,trim)},pieces.size,geometry)
                    }
                    if(pieces.size%3==0)delay(17)
                }
                displayed=true
                bakedAt=SystemClock.elapsedRealtime()
                Log.i(TAG,"ROOM_MAPPED pieces=${pieces.size} sky=${pieces.count{it.layer==Layer.SKY}} deck=${pieces.count{it.layer==Layer.DECK}} last=$maxBand")
            } catch(c:CancellationException) { throw c }
              catch(t:Throwable) {
                failed=true
                if(!trim)StarCabinStore.closeRoomSky(true)
                Log.e(TAG,"ROOM_NOT_MAPPED",t)
            }
        }
    }
    fun tickMainThread(home:Boolean,wants:Boolean,eye:Vector3?,yaw:Float,origin:Vector3?,warm:Boolean,furniture:Boolean=false,lights:Boolean=true) {
        if(bridgeTrim!=furniture){clear();bridgeTrim=furniture;waitStart=0}
        val now=SystemClock.elapsedRealtime()
        val dt=(now-previous)*.001f
        previous=now
        if(!home || !started) {
            if(busy!=null) clear()
            waitStart=0
            return
        }
        if(!wants) {
            waitStart=0
            if(failed) {
                if(busy!=null)clear()
                return
            }
        }
        if(scanned.isEmpty() || eye==null) {
            if(busy!=null)clear()
            if(wants) {
                if(waitStart==0L)waitStart=now
                if(!furniture && now-waitStart>3000L) StarCabinStore.closeRoomSky(true)
            }
            return
        }
        if(displayed && (seenRemoval!=removals.get() || (furniture &&
            (scanned.size>bakedCount+2 || abs(headingAtBake-yaw)>1f ||
            origin!=null && (origin.v()-sourceAtBake).length()>.035f)) ||
            wave.amount==0f && (abs(headingAtBake-yaw)>12f ||
            (eye.v()-(originAtBake?:eye.v())).length()>.38f ||
            scanned.size>bakedCount+2))) clear()
        if(busy==null && (wants || warm && (bakedAt==0L || now-bakedAt>7000L))) {
            waitStart=0
            failed=false
            val angle=yaw*PI.toFloat()/180f
            // At rest, prewarm the rings around a raised left wrist.
            val dock=V(-.134f*cos(angle)-.54f*sin(angle),-.14f,.134f*sin(angle)-.54f*cos(angle))
            prepare(eye.v(),yaw,if(wants && origin!=null) origin.v() else eye.v()+dock)
        }
        if(!displayed || (!wants && wave.amount==0f))return
        val before=wave.amount
        wave.advance(dt,wants)
        if(!wants && wave.amount<=0f) {
            Log.i(TAG,"ROOM_RESTORED")
            root.enabled=false
            for(p in pieces){p.node.enabled=false;p.level=-1f}
            return
        }
        val lampChange=lampsOn!=lights
        lampsOn=lights
        if(before==wave.amount && !lampChange)return
        root.enabled=true
        for(p in pieces) {
            val t=wave.coverage(p.band,maxBand)
            if(t==p.level && !lampChange)continue
            p.level=t
            p.node.enabled=t>.005f
            val edge=4*t*(1-t)
            when(val mat=p.mat){
                is PhysicallyBasedMaterial->{
                    val opacity=when(p.layer){
                        Layer.DECK->.94f; Layer.LAND->.93f;Layer.FLOOR->.91f;else->.998f
                    }
                    mat.setBaseColor(Color4(1f+.49f*edge,.95f+.19f*edge,.91f,opacity*t))
                    if(p.layer==Layer.VAULT||p.layer==Layer.WALL||p.layer==Layer.AFT||p.layer==Layer.PORT||p.layer==Layer.STARBOARD){
                        val k=t*(if(lights)1.9f else .09f)
                        mat.setEmissiveColor(Color4(k,k*.60f,k*.24f,1f))
                    }
                }
                is UnlitMaterial->{
                    val alpha=when(p.layer){ Layer.SKY->.945f; Layer.DECK->.66f; else->.24f }*t
                    val c=if(p.layer==Layer.LAND)Color4(.47f,.73f,1.04f,alpha) else Color4(.98f,1.01f,1.13f,alpha)
                    mat.setBaseColor(if(edge>.01f)Color4(1f+edge,1f+edge*1.9f,1f+edge*2f,(alpha+edge*.31f).coerceAtMost(.97f)) else c)
                }
            }
        }
        if(wave.amount>=1f)Log.i(TAG,"ROOM_FULL pieces=${pieces.size}")
    }
    fun stop() {
        started=false
        gateJob?.cancel();gateJob=null;map=null;published=-1L
        subscription?.cancel()
        subscription=null
        clear()
        scanned.clear()
        StarCabinStore.closeRoomSky(false)
        runCatching{MeshTrackingManager.stop()}
    }
}

