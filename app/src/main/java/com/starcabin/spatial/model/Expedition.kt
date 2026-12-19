package com.starcabin.spatial.model

import kotlin.math.*

internal data class Cue(val actor:String,val text:String,val duration:Float)
internal class Expedition {
    enum class Port { MAP, BAR, SHOP, SCRAP, RACE, EMBER, OCEAN, RUIN, ANCHOR, DARK, REST, HOME }
    data class Gate(val x:Float,val y:Float,val z:Float,val radius:Float)
    data class View(val title:String="",val line:String="",val controls:List<String> = emptyList(),val prompt:String="")
    var port=Port.MAP; private set
    var crew=false; private set
    var coins=150; private set
    var cargo=0; private set
    var sold=0; private set
    var race=false; private set
    var trophy=false; private set
    var tank=false; private set
    var instrument=false; private set
    var escaped=false; private set
    var rested=false; private set
    var alerted=false; private set
    var discoveries=0; private set
    var rank=0; private set
    var focus=""; private set
    var drink=""; private set
    var progress=0; private set
    var hint=""; private set
    var epoch=0; private set
    var current:String?=null; private set
    var remaining=0f; private set
    private val pending=ArrayDeque<String>()
    private var onFinish:()->Unit={}
    var emit:(String)->Unit={}
    val talking get()=current!=null
    val signal get()=crew&&(discoveries.countOneBits()>=2||(discoveries!=0&&(race||cargo+sold>0)))
    fun speak(vararg ids:String,then:()->Unit={}){
        require(!talking)
        pending.addAll(ids)
        onFinish=then
        next()
    }
    private fun next(){
        current=pending.removeFirstOrNull()
        epoch++
        val id=current
        if(id==null){val end=onFinish;onFinish={};end();return}
        remaining=voiceBook.getValue(id).duration+.14f
        emit(id)
    }
    fun clearSpeech(){pending.clear();current=null;onFinish={};epoch++}
    fun tickSpeech(dt:Float,playing:Boolean){
        if(!talking)return
        remaining-=dt
        if(remaining<=0 && (!playing||remaining < -3f))next()
    }
    fun line()=current?.let{val v=voiceBook.getValue(it);v.actor+"　"+v.text}.orEmpty()
    private val visited=linkedSetOf(0)
    val route get()=(visited+5).toList()
    var folded=false; private set
    var trailTime=0f; private set
    fun rescue(){crew=true;visited.add(2)}
    fun enter(p:Port){
        if(!preview)when(p){
            Port.EMBER->visited.add(4)
            Port.OCEAN->visited.add(6)
            Port.RUIN->visited.add(3)
            Port.BAR,Port.RACE->visited.add(1)
            Port.ANCHOR->visited.add(5)
            else->Unit
        }
        if(p!=Port.HOME)folded=false
        if(p==Port.HOME)trailTime=0f
        if(p==Port.BAR&&port!=Port.SHOP){barX=0f;barZ=3.65f}
        calibration=0f;port=p;progress=0;focus="";drink="";hint="";epoch++
        when(p){
            Port.MAP->if(signal&&!alerted){alerted=true;speak("wormholeAlert")}
            Port.BAR->speak("barWelcome")
            Port.SCRAP->speak("salvageTip")
            Port.RACE->{resetFlight();speak("raceStart")}
            Port.DARK->{resetFlight();speak("wormholeBlackout")}
            Port.REST->speak("silverSaved")
            else->Unit
        }
    }
    private fun talk(who:String){
        focus=who;drink=""
        when(who){
            "科拉-弦"->speak("bonevane1","bonevane2","bonevane3")
            "砾脉"->speak("basalt1","basalt2"){enter(Port.SHOP);focus="砾脉"}
            "风棘"->speak("aerocrest1","aerocrest2","aerocrest3")
            "诺亚-烷"->if(escaped)speak("after1","after2","after3")
                else speak("methane1","methane2",if(crew)"methane3" else "early3")
        }
    }
    private fun pay(n:Int,action:()->Unit){
        if(coins<n){hint="还差 ${n-coins} 星币，去打捞或参加竞速吧";return}
        coins-=n;action()
    }
    private val tunnel=listOf(0 to 0,8 to 1,12 to 7,4 to 9,-4 to 4,-10 to -4,-2 to -7)
        .mapIndexed{i,p->Gate(p.first.toFloat(),p.second.toFloat(),22f+i*28,6.8f-i*.25f)}
    private val track=listOf(Gate(0f,0f,65f,28f),Gate(38f,12f,210f,28f),Gate(92f,26f,370f,28f),Gate(64f,8f,545f,28f),
        Gate(-18f,-14f,715f,28f),Gate(-96f,10f,885f,28f),Gate(-54f,32f,1060f,28f),Gate(0f,18f,1245f,28f))
    val opponents=FloatArray(3)
    val laneX=floatArrayOf(-7.5f,7.8f,-3.6f)
    val laneY=floatArrayOf(2.4f,1.6f,-3.2f)
    private val pace=floatArrayOf(.056f,.053f,.049f)
    var boost=0f;private set
    var heading=0f;private set
    var pitch=0f;private set
    var thrusterTier=1
    var barX=0f;private set
    var barZ=3.65f;private set
    private fun raceStep(h:Float,g:Gate):Boolean{
        for(i in opponents.indices)opponents[i]=min(.995f,opponents[i]+h*pace[i]*(.94f+.12f*sin(clock*1.7f+laneX[i])))
        val dx=g.x-x;val dy=g.y-y;val dz=g.z-z
        val d=hypot(hypot(dx,dy),dz)
        val moving=thrust||boost>0
        boost=max(0f,boost-h)
        if(moving&&d>.5f){
            val speed=(if(thrust)148f else 96f)+(if(boost==0f)0f else if(thrusterTier>=2)160f else 115f)
            val k=min(1f,speed*h/d)
            x+=dx*k+aimX.coerceIn(-1f,1f)*32*h
            y+=dy*k+aimY.coerceIn(-1f,1f)*24*h
            z+=dz*k
            heading+=(atan2(dx,dz)-heading)*min(1f,h*6.5f)
            pitch+=(atan2(dy,hypot(dx,dz))-pitch)*min(1f,h*6.5f)
        }
        aimX-=aimX.coerceIn(-h,h);aimY-=aimY.coerceIn(-h,h)
        if(d>=28f)return false
        boost=2.2f
        return true
    }
    val gates get()=if(port==Port.DARK)tunnel else track
    var x=0f; private set
    var y=0f; private set
    var z=0f; private set
    var clock=0f; private set
    var misses=0; private set
    var thrust=false; private set
    var recovery=0f; private set
    private var backX=0f;private var backY=0f;private var backZ=0f
    private var braking=false
    private var vx=0f;private var vy=0f;private var vz=0f
    private var aimX=0f;private var aimY=0f
    private fun resetFlight(){
        x=0f;y=0f;z=if(port==Port.RACE)-12f else 0f;boost=0f;heading=0f;pitch=0f
        for(i in opponents.indices)opponents[i]=.018f+i*.006f
        aimX=0f;aimY=0f
        braking=false;vx=0f;vy=0f;vz=0f;clock=0f;misses=0;rank=0;thrust=false;recovery=0f
    }
    val flying get()=port==Port.DARK||port==Port.RACE&&rank==0
    var preview=false; private set
    private var finale=-1f
    var calibration=0f;private set
    private var sceneTime=0f
    private fun embrace(){
        if(!preview)rested=true
        enter(Port.HOME);speak("silverRest"){finale=0f}
    }
    fun fly(dt:Float){
        if(port==Port.HOME&&rested&&!preview)trailTime+=dt
        if(finale>=0f){finale+=dt;return}
        if(port==Port.ANCHOR&&calibration>0f){
            calibration+=dt
            if(calibration>=1.85f){sceneTime=0f;enter(Port.DARK)}
            return
        }
        if(preview&&!talking){
            sceneTime+=dt
            when(port){
                Port.ANCHOR->{
                    progress=when{sceneTime>7f->2;sceneTime>5.7f->1;else->0}
                    if(sceneTime>=8.15f)calibration=.01f
                }
                Port.REST->if(sceneTime>=1.8f)embrace()
                else->Unit
            }
        }
        if(!flying||talking)return
        var left=dt.coerceIn(0f,.25f)
        while(left>0&&flying){
            val h=min(left,1f/120);left-=h
            clock+=h
            val g=gates[progress]
            if(preview){aimX=g.x;aimY=g.y;thrust=true}
            if(port==Port.RACE){if(!raceStep(h,g))continue}else{
            if(recovery>0){
                val last=gates.getOrNull(progress-1)
                recovery=max(0f,recovery-h)
                val t=recovery/.96f;val k=t*t*(3f-2*t)
                x=(last?.x?:0f)*(1-k)+backX*k
                y=(last?.y?:0f)*(1-k)+backY*k
                z=(last?.z?:0f)*(1-k)+backZ*k
                aimX=x;aimY=y
                continue
            }
            val side=((aimX-x)*5/13).coerceIn(-1f,1f)
            val lift=((aimY-y)*5/13).coerceIn(-1f,1f)
            val gain=13f/max(1f,hypot(side,lift))
            val speed=if(!thrust)0f else if(hypot(g.x-x,g.y-y)>g.radius-1&&g.z-z<13)10f else 20f
            fun accelerate(v:Float,target:Float,rate:Float):Float{
                val drag=if(braking)26f else if(target==0f)17f else rate
                val out=v+(target-v)*(1-exp(-drag*h))
                return if(abs(out)<.001f)0f else out
            }
            vx=accelerate(vx,side*gain,10f);vy=accelerate(vy,lift*gain,10f);vz=accelerate(vz,speed,5f)
            x=(x+vx*h).coerceIn(-19f,19f);y=(y+vy*h).coerceIn(-16f,16f);z+=vz*h
            if(z<g.z)continue
            if(hypot(x-g.x,y-g.y)>g.radius-1.25f){
                backX=x;backY=y;backZ=z;misses++;recovery=.96f;thrust=false;vx=0f;vy=0f;vz=0f;hint="偏离星环，回到上一环重新对准";return
            }
            }
            hint="";progress++
            if(progress<gates.size)continue
            thrust=false
            if(port==Port.DARK){if(!preview)escaped=true;sceneTime=0f;enter(Port.REST);return}
            rank=1+opponents.count{it>=.97f};race=true
            val prize=listOf(180,120,85,50)[rank-1];coins+=prize
            if(rank<=2)trophy=true
            hint="第 ${rank} 名　＋$prize 星币"+if(rank<=2)"　获得奖杯" else ""
            epoch++
        }
    }

    private fun controls():List<String> = when(port){
        Port.MAP->buildList {
            addAll(listOf("异星酒吧","星环竞速","碎星打捞","余烬星","双星海","戴森遗迹"))
            if(signal&&!escaped)add("黑洞虫洞")
            add("星潮观演");add("生活舱");add(if(crew)"自由航行" else "返回驾驶舱")
        }
        Port.BAR->listOf("科拉-弦","砾脉","风棘","诺亚-烷","拿铁 15","极光特调 25","去竞速","星图","前走","后退","左移","右移")
        Port.SHOP->buildList{if(cargo>0)add("卖出奇物");if(!tank)add("鱼缸 65");if(!instrument)add("星仪 110");add("回酒吧");add("星图")}
        Port.SCRAP->listOf(listOf("瞄准残骸","激光切割","收回奇物")[progress],"星图")
        Port.RACE,Port.DARK->if(rank>0)listOf("再赛一场","星图") else buildList{
            add("向左");add("向右");add("上升");add("下降")
            add(if(thrust)"制动" else "推进");if(port==Port.RACE)add("星图")
        }
        Port.EMBER->listOf(listOf("进入冰窟","拂去积雪","取下紫晶")[progress],"星图")
        Port.OCEAN->listOf(listOf("放下探灯","跟随光群","穿过钟拱")[progress],"星图")
        Port.RUIN->listOf(listOf("靠近裂缝","校准机械臂","撑开裂缝")[progress],"星图")
        Port.ANCHOR->if(calibration>0f)emptyList() else listOf(if(progress<2)"熔断锁扣 ${progress+1}/2" else "机械臂归位","星图")
        Port.REST->listOf("捧起银绒")
        Port.HOME->if(folded)listOf("重新展开星舱") else buildList{
                if(rested){add("重看星迹");add("收起驾驶台");add("继续远航")}
                if(tank)add("投喂");add("星图");add(if(crew)"自由航行" else "返回驾驶舱")}
    }
    fun view():View{
        if(finale>=0f)return View("星舱枕梦","谢谢你，舰长。这一路，银绒也把你带回了家。",if(finale>=8.4f)listOf("继续冒险") else emptyList())
        val title=when(port){
            Port.MAP->"远征星图";Port.BAR->"天穹七号 · 咖啡吧";Port.SHOP->"砾脉 · 奇物交易"
            Port.RACE->"108.6 MHz · 星环峡谷";Port.SCRAP->"碎星打捞";Port.EMBER->"余烬星"
            Port.OCEAN->"双星海";Port.RUIN->"戴森遗迹";Port.ANCHOR->"118.4 MHz · 主锚点"
            Port.DARK->"银绒引航";Port.REST->"返回星海";Port.HOME->"生活舱"
        }
        val prompt=when{
            flying->{
                val g=gates[progress]
                fun axis(n:Float,a:String,b:String)=if(abs(n)<1.5f)"" else (if(n>0)a else b)+abs(n).roundToInt()+"米 "
                "第 ${progress+1}/${gates.size} 环　"+axis(g.x-x,"右","左")+axis(g.y-y,"上","下")+"前方 ${max(0,(g.z-z).roundToInt())} 米"
            }
            port==Port.MAP->if(!crew)"回驾驶舱，跟随呼救信号找到银绒" else if(escaped)"屏障已恢复 · 可自由探索" else if(signal)"主锚点偏移 · 已标记黑洞虫洞" else "探索两地，或探索一地后完成打捞或竞速　已探索 ${discoveries.countOneBits()} 处"
            port==Port.SHOP->"待出售奇物 $cargo 件 · 每件 45 星币"
            port==Port.REST->"银绒耗尽了力气，捧起它，让它暖和起来"
            port==Port.ANCHOR->"分两次熔断过载锁扣，再用机械臂校准锚点"
            else->""
        }
        if(preview)return View("星潮观演　·　$title",line().ifEmpty{if(port==Port.ANCHOR)"主锚点偏移，正在解除过载锁扣 "+progress+"/2" else if(port==Port.REST)"正在为银绒回暖" else prompt},if(talking)emptyList() else listOf("退出观演"))
        return View("$title　·　$coins 星币",line().ifEmpty{hint.ifEmpty{prompt}},if(talking||recovery>0)emptyList() else controls(),if(hint.isNotEmpty()||talking)prompt else "")
    }
    var leave=false; private set
    fun open(){leave=false;enter(Port.MAP)}
    fun act(key:String,stamp:Int=epoch){
        if(stamp!=epoch||talking)return
        if(finale>=0f){
            if(finale>=8.4f&&key=="继续冒险"){
                finale=-1f
                if(preview){preview=false;enter(Port.MAP)}else enter(Port.HOME)
            }
            return
        }
        if(preview){if(key=="退出观演"){preview=false;recovery=0f;enter(Port.MAP)};return}
        if(recovery>0||key !in controls())return
        epoch++;hint=""
        when(key){
            "自由航行","返回驾驶舱"->leave=true
            "收起驾驶台"->{folded=true;hint="银河与银绒都在身边"}
            "重新展开星舱"->{folded=false;hint="驾驶台已展开"}
            "重看星迹"->{trailTime=0f;hint="旅途星迹 · 已连接 "+route.size+" 处航点"}
            "继续远航","星图"->enter(Port.MAP)
            "异星酒吧","回酒吧"->enter(Port.BAR)
            "去竞速","星环竞速","再赛一场"->enter(Port.RACE)
            "生活舱"->enter(Port.HOME)
            "碎星打捞"->enter(Port.SCRAP)
            "余烬星"->enter(Port.EMBER)
            "双星海"->enter(Port.OCEAN)
            "戴森遗迹"->enter(Port.RUIN)
            "星潮观演"->{preview=true;sceneTime=0f;enter(Port.ANCHOR)}
            "黑洞虫洞"->enter(Port.ANCHOR)
            "科拉-弦","砾脉","风棘","诺亚-烷"->talk(key)
            "拿铁 15","极光特调 25"->{
                val latte=key=="拿铁 15"
                pay(if(latte)15 else 25){focus="科拉-弦";drink=if(latte)"latte" else "ice";speak(drink+"1",drink+"2",drink+"3")}
            }
            "卖出奇物"->{cargo--;sold++;coins+=45;hint="交易完成　＋45 星币"}
            "鱼缸 65"->pay(65){tank=true;hint="鱼缸已送到生活舱"}
            "星仪 110"->pay(110){instrument=true;hint="星仪已送到生活舱"}
            "投喂"->{progress++;hint="鱼群正在靠近饲料"}
            "向左","向右"->if(port==Port.RACE)aimX=if(key=="向左")-.2f else .2f else aimX=(aimX+if(key=="向左")-4 else 4).coerceIn(-19f,19f)
            "上升","下降"->if(port==Port.RACE)aimY=if(key=="上升").2f else -.2f else aimY=(aimY+if(key=="上升")4 else -4).coerceIn(-16f,16f)
            "前走","后退"->barZ=(barZ+if(key=="前走")-.5f else .5f).coerceIn(-1.05f,3.65f)
            "左移","右移"->barX=(barX+if(key=="左移")-.5f else .5f).coerceIn(-1.35f,1.81f)
            "推进"->{thrust=true;braking=false}
            "制动"->{thrust=false;braking=true}
            "捧起银绒"->embrace()
            else->when(port){
                Port.ANCHOR->if(progress<2)progress++ else calibration=.01f
                Port.SCRAP->if(++progress==3){cargo++;progress=0;hint="奇物已入库 · 可以找砾脉出售"}
                Port.EMBER,Port.OCEAN,Port.RUIN->if(++progress==3){
                    val bit=when(port){Port.EMBER->1;Port.OCEAN->2;else->4}
                    discoveries=discoveries or bit;enter(Port.MAP);hint="已记录发现 · 星图已更新"
                }
                else->Unit
            }
        }
    }
}

internal fun Expedition.legSpeech(leg:RescueFlight.Leg){
    when(leg){
        RescueFlight.Leg.CALL->speak("earthClimb","earthOrbit","CALL")
        RescueFlight.Leg.SIGNAL->speak("distress","echoMap","survivor")
        RescueFlight.Leg.RELEASE->speak("RELEASE","fracture","retrieve","cutoff")
        RescueFlight.Leg.DOCK->speak("welcome","visitor","DOCK")
        RescueFlight.Leg.ONLINE->speak("adopt","ONLINE")
        RescueFlight.Leg.FREE->Unit
        else->speak(leg.name)
    }
}
