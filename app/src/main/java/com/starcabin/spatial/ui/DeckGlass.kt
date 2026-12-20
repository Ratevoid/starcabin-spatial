package com.starcabin.spatial.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.*
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pico.spatial.ui.design.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import com.starcabin.spatial.model.*
import com.starcabin.spatial.StarCabinActionBridge

private val honey=Color(0xffffd098)
@Composable internal fun DeckGlass(kind:Int, action:(Int)->Unit){
    val s by StarCabinStore.state.collectAsState()
    val f=s.fix
    val shape=RoundedCornerShape(28.dp)
    val sheet=Modifier.fillMaxSize().background(Color(0xf314181c),shape).border(2.dp,Color(0xffa9875c),shape)
    @Composable fun key(text:String,click:()->Unit){
        Text(text,color=honey,fontSize=32.sp,maxLines=1,modifier=Modifier.background(Color(0x26ffc571),RoundedCornerShape(14.dp)).clickable(onClick=click).padding(18.dp,10.dp))
    }
    if(kind==3||kind==4){
        Row(sheet.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly){
            if(kind==3){
                key("星图"){action(0)};key("收藏"){action(1)};key("星门"){action(2)}
            }else{
                key("星图"){action(0)}
                Text("航向 "+((f.heading%360+360)%360).toInt()+"°    "+f.speed.toInt()+" m/s    "+SystemMap.distance(f.range()),color=honey,fontSize=36.sp,maxLines=1)
                key("远征"){action(9)};key("多窗"){action(1)};key("仪表"){action(3)}
            }
        }
        return
    }
    Column(sheet.padding(horizontal=32.dp,vertical=14.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            Text(listOf("随船收藏","航线","船况")[kind],fontSize=38.sp,color=honey)
            key("收起"){action(4+kind)}
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            when(kind){
                0->s.collectedRelics.forEach { relic->
                    key(relic.titleZh){StarCabinStore.inspectRelic(relic)}
                    if(s.inspectedRelic==relic)key("切换摆放"){StarCabinActionBridge.onRequestTradeOrPlaceTrophy?.invoke(relic)}
                }
                1->{
                    val p by FlightChart.plan.collectAsState()
                    val dest=p?.target?:f.goal
                    Text(dest.titleZh,color=Color.White,fontSize=38.sp)
                    Text(SystemMap.distance(f.range(dest)),color=honey,fontSize=35.sp)
                    Row(horizontalArrangement=Arrangement.spacedBy(14.dp)){
                        key("星图"){action(0)}
                        key("巡航"){FlightChart.order(Drive.CRUISE,dest)}
                    }
                }
                else->{
                    Text("推进  "+(s.throttle*100).toInt()+" %",color=Color.White,fontSize=40.sp)
                    Text("航速  "+f.speed.toInt()+" m/s",color=honey,fontSize=34.sp)
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        key("制动"){FlightChart.order(Drive.BRAKE)}
                        key("系统多窗"){StarCabinActionBridge.onRequestToggleDetachedWindows?.invoke()}
                    }
                }
            }
        }
        Box(Modifier.height(58.dp).fillMaxWidth(),contentAlignment=Alignment.Center){
            Box(Modifier.size(290.dp,13.dp).background(honey,RoundedCornerShape(7.dp)))
        }
    }
}

@Composable internal fun ExpeditionGlass(feed:kotlinx.coroutines.flow.StateFlow<Pair<Int,Expedition.View>>,act:(Int,String)->Unit){
    val packet by feed.collectAsState()
    val (stamp,v)=packet
    val form=RoundedCornerShape(32.dp)
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
    Column(Modifier.fillMaxWidth().wrapContentHeight().background(Color(0xBF091526),form).border(2.dp,Color(0xAAEBC184),form)
        .padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
        val mix by com.starcabin.spatial.audio.CabinSoundEngine.mix.collectAsState()
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(v.title,color=honey,fontSize=if(v.title=="星舱枕梦")48.sp else 28.sp,maxLines=1)
            Text(if(mix.muted)"恢复声音" else if(mix.music)"音乐 · 开" else "开启音乐",color=honey,fontSize=28.sp,
                modifier=Modifier.clickable{com.starcabin.spatial.audio.CabinSoundEngine.change{
                    if(it.muted)it.copy(muted=false,music=true) else it.copy(music=!it.music)
                }}.padding(horizontal=20.dp,vertical=4.dp))
        }
        if(v.year!=0)ComparatorPlate(v){act(stamp,it)} else Text(v.line,color=Color.White,fontSize=if(v.line.length>56)28.sp else 34.sp,maxLines=if(v.controls.isEmpty())6 else 2)
        if(v.prompt.isNotBlank()&&v.controls.size<=5)Text(v.prompt,color=Color(0xffa3d5de),fontSize=25.sp,maxLines=1)
        v.controls.chunked(if(v.controls.size>8)5 else 4).forEach { keys->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                for(key in keys){
                    val accent=key=="推进"||key=="黑洞虫洞"||key=="首航救援"
                    Box(Modifier.weight(1f).height(if(v.controls.size>10)61.dp else 78.dp).background(if(accent)honey else Color(0xFF254057),RoundedCornerShape(18.dp))
                        .then(if(key=="松手推离")Modifier.pointerInput(stamp,key){
                            var dx=0f;var dy=0f
                            detectDragGestures(onDragStart={dx=0f;dy=0f},onDragEnd={
                                act(stamp,"推离,"+dx.coerceIn(-1f,1f)+","+dy.coerceIn(-1f,1f))
                            }){change,delta->
                                change.consume()
                                dx+=delta.x/maxOf(size.width,240)
                                dy+=delta.y/maxOf(size.height,240)
                            }
                        }.clickable{act(stamp,key)} else if(key=="转动藏品")Modifier.pointerInput(stamp,key){
                            detectDragGestures { change,delta->
                                change.consume()
                                act(stamp,"转角,"+(delta.x*180f/size.width))
                            }
                        }.clickable{act(stamp,key)} else if(key in listOf("向前","向后","往左","往右","左转","右转","向上","向下") && "向前" in v.controls)
                            Modifier.pointerInput(stamp,key){
                                detectTapGestures(onPress={
                                    val released=withTimeoutOrNull(210L){tryAwaitRelease()}
                                    if(released==true)act(stamp,key)
                                    else if(released==null){
                                        act(stamp,"按住"+key)
                                        try{tryAwaitRelease()}finally{act(stamp,"停止移动")}
                                    }
                                })
                            } else Modifier.clickable{act(stamp,key)}),contentAlignment=Alignment.Center){
                        Text(key,color=if(accent)Color(0xff161d27) else Color.White,fontSize=29.sp,maxLines=1)
                    }
                }
            }
        }
    }
}
}

@Composable private fun ComparatorPlate(v:Expedition.View,act:(String)->Unit){
    val turn=remember(v.angle){mutableStateOf(v.angle)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Canvas(Modifier.size(300.dp)
            .pointerInput(v.year,v.angle){
                detectTapGestures { p->
                    val x=p.x*340/size.width-170
                    val y=p.y*340/size.height-170
                    act("底片点,$x,$y")
                }
            }.pointerInput(v.year,v.angle){
                var start=0f
                var rotating=false
                detectDragGestures(onDragStart={p->
                    val q=p-Offset(size.width/2f,size.height/2f)
                    rotating=q.getDistance()>size.width*95/340f
                    start=atan2(q.y,q.x)*57.29578f-turn.value
                },onDragEnd={if(rotating)act("底片角,"+turn.value)},onDragCancel={turn.value=v.angle}){change,_->
                    if(rotating){
                        val q=change.position-Offset(size.width/2f,size.height/2f)
                        turn.value=(atan2(q.y,q.x)*57.29578f-start+540)%360-180
                        change.consume()
                    }
                }
            }){
            val k=size.width/340
            drawCircle(Brush.radialGradient(listOf(Color(0xff0e1b2c),Color(0xff07101b),Color(0xff1c150c))))
            rotate(turn.value){
                val line=Color(0x38ebc076)
                fun at(x:Float,y:Float)=center+Offset(x*k,y*k)
                drawLine(line,at(-160f,0f),at(160f,0f),k)
                drawLine(line,at(0f,-160f),at(0f,160f),k)
                for(r in listOf(52,104,148))drawCircle(line,r*k,style=Stroke(k))
                var seed=4077
                fun rnd():Float {seed=seed*1664525+1013904223;return (seed.toLong() and 4294967295L)/4294967296f}
                repeat(88){
                    val r=18+135*sqrt(rnd());val a=rnd()*6.2831853f
                    val s=.9f+2.1f*rnd()
                    drawCircle(if(rnd()>.65f)Color(0xffffe3b3) else Color(0xffbfe8ff),k*s,at(cos(a)*r,sin(a)*r))
                }
                val old=at(-34f,26f);val new=at(42f,-28f);val pt=if(v.year==1998)old else new
                drawCircle(Color(0xff010204),13.5f*k,pt)
                drawCircle(if(v.marked)honey else Color(0x7a87d4ff),16.5f*k,pt,style=Stroke(k*1.8f))
                if(v.marked)drawLine(honey,old,new,2*k)
            }
        }
        Text("${v.year}　·　${turn.value.roundToInt()}°\n"+v.line,color=honey,fontSize=28.sp,modifier=Modifier.weight(1f).padding(15.dp))
    }
}
