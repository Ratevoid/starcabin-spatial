package com.starcabin.spatial.content

import android.content.Context
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import org.json.JSONObject
import kotlinx.coroutines.*
import kotlin.math.*

/** Original room transforms sampled from awakening/rooms/airframe in metres.
 * Only the nodes with changing transforms are written each tick. */
internal class V87Home {
    private var nodes=emptyArray<Entity?>()
    private var names=emptyArray<String>()
    private var rooms=emptyList<List<List<FloatArray>>>()
    private var cursor=-1
    private var selected=-1
    private var requested=1
    private var complete=false
    private lateinit var parents:JSONObject
    var room=1
        private set
    fun switchRoom(){
        requested=(requested+1)%4
        if(complete)room=requested
    }
    fun attach(model:Entity,final:Boolean){
        val incoming=mutableListOf<Pair<Entity,Int>>()
        fun scan(e:Entity){
            val id=e.getName().removePrefix("V87_").toIntOrNull()
            if(id!=null&&id in nodes.indices)incoming.add(e to id)
            e.getChildren().forEach(::scan)
        }
        scan(model)
        for((e,id) in incoming){
            val p=checkNotNull(nodes[parents.getInt(id.toString())]){"Missing parent for $id"}
            e.enabled=false
            e.getParent()?.removeChild(e)
            p.addChild(e)
            nodes[id]=e
        }
        cursor=-1
        if(final){
            complete=nodes.all{it!=null}
            if(complete)room=requested
        }
        android.util.Log.i("StarCabinScene","HOME_ATTACH count="+incoming.size+" total="+nodes.count{it!=null})
    }
    val loaded get()=nodes.isNotEmpty()
    private val controls=mutableListOf<Pair<Entity,Int>>()
    fun addControl(e:Entity,index:Int){controls+=e to index;cursor=-1}
    suspend fun bind(context:Context,model:Entity){
        val json=withContext(Dispatchers.IO){
            JSONObject(context.assets.open("v87/home.json").bufferedReader().use{it.readText()})
        }
        parents=withContext(Dispatchers.IO){
            JSONObject(context.assets.open("v87/parents.json").bufferedReader().use{it.readText()})
        }
        val labels=json.getJSONArray("names")
        names=Array(labels.length()){labels.getString(it)}
        val seq=json.getJSONArray("sequence")
        rooms=List(seq.length()){i->
            val series=seq.getJSONArray(i)
            List(series.length()){j->
                val deltas=series.getJSONArray(j)
                List(deltas.length()){k->
                    val op=deltas.getJSONArray(k)
                    FloatArray(op.length()){op.getDouble(it).toFloat()}
                }
            }
        }
        val table=arrayOfNulls<Entity>(names.size)
        fun scan(e:Entity){
            val id=e.getName().removePrefix("V87_").toIntOrNull()
            if(id!=null&&id in table.indices){table[id]=e;e.enabled=false}
            e.getChildren().forEach(::scan)
        }
        scan(model)
        android.util.Log.i("StarCabinScene","V87_HOME nodes="+table.count{it!=null}+"/"+names.size)
        nodes=table
        draw(-1f)
    }
    // saloon.js berthShip uses a separate hull, independent of active room.
    fun berthShip(parent:Entity){
        val id=names.indexOf("PressureHull")
        require(id>=0)
        val hull=requireNotNull(nodes[id]).clone(Entity.CloneOptions(true,true))
            ?: error("Cannot clone PressureHull")
        val pose=mutableMapOf<Int,FloatArray>()
        for(frame in rooms[1])for(op in frame){
            val key=op[0].toInt()
            if(op.size>1)pose[key]=op else pose.remove(key)
        }
        fun restore(e:Entity){
            val i=e.getName().removePrefix("V87_").toIntOrNull()
            if(i!=null){
                val op=pose[i]
                e.enabled=op!=null&&names[i]!="Ion wake"
                if(op!=null){
                    e.place(Vector3(op[1],op[2],op[3]))
                    e.tf()?.setQuaternion(Quat(op[4],op[5],op[6],op[7]))
                    e.scaleVec(op[8],op[9],op[10])
                }
            }
            e.getChildren().forEach(::restore)
        }
        restore(hull)
        hull.enabled=true
        hull.place(Vector3(0f,0f,-2.27f))
        parent.addChild(hull)
        parent.place(Vector3(.12f,1.36f,-8.56f))
        parent.rotEuler(0f,-.56f*57.29578f,0f)
        parent.scaleTo(.361f)
        android.util.Log.i("StarCabinScene","V87_BERTH children="+hull.getChildren().count{it.enabled})
    }

    fun draw(time:Float,folded:Boolean=false){
        if(!loaded)return
        val track=room+if(folded)4 else 0
        val frames=rooms[track]
        val index=if(time<0)0 else min(frames.lastIndex,1+(time*30).toInt())
        if(selected!=track||index<cursor||cursor<0){
            nodes.forEach{it?.enabled=false}
            cursor=-1;selected=track
        }
        if(index==cursor)return
        for(f in cursor+1..index)for(op in frames[f]){
            val id=op[0].toInt()
            val e=nodes[id]?:continue
            e.enabled=op.size>1
            if(op.size>1){
                e.place(Vector3(op[1],op[2],op[3]))
                // RoomAxes carries the desktop room yaw, while Writer and the
                // instruments are siblings in desk space. Align only the room shell.
                if(names[id]=="RoomAxes")e.rotEuler(0f,0f,0f)
                else e.tf()?.setQuaternion(Quat(op[4],op[5],op[6],op[7]))
                e.scaleVec(op[8],op[9],op[10])
            }
        }
        val u=((time-.83f)/1.89f).coerceIn(0f,1f)
        val rise=u*u*(3-2*u)
        val inset=when(room){2->.026f;3->.076f;else->0f}
        val h=if(room==0)-.315f else 0f
        for((e,i) in controls){
            e.enabled=i>=4||(!folded&&rise>.001f)
            if(i<4)e.scaleVec(1f,max(.005f,rise),1f)
            e.place(when(i){
                0->Vector3(-.416f+inset,0f,.122f)
                1->Vector3(.416f-inset,0f,.122f)
                2->Vector3(.416f-inset,.039f*rise,.174f)
                3->Vector3(-.465f+inset,.019f*rise,.184f)
                4->Vector3(.224f,h,-.184f)
                5->Vector3(-.265f,h,-.223f)
                else->Vector3(.13f,h,.036f)
            })
        }
        cursor=index
    }
}
