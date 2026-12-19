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
    var room=1
    val loaded get()=nodes.isNotEmpty()
    private val controls=mutableListOf<Pair<Entity,Int>>()
    fun addControl(e:Entity,index:Int){controls+=e to index;cursor=-1}
    suspend fun bind(context:Context,model:Entity){
        val json=withContext(Dispatchers.IO){
            JSONObject(context.assets.open("v87/home.json").bufferedReader().use{it.readText()})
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
                e.tf()?.setQuaternion(Quat(op[4],op[5],op[6],op[7]))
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
