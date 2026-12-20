package com.starcabin.spatial.model

import com.starcabin.spatial.model.Expedition.Port
import kotlin.math.*

internal class FieldTrip {
    data class Point(val x:Float,val z:Float,val y:Float=0f)
    var site=Port.MAP
    var held=""
    var floorHeight:(Float,Float)->Float={_,_->1f}
    fun sampleLocal(dx:Float,dz:Float):Float{
        val h=floorHeight(x+dx*cos(angle)-dz*sin(angle),z+dx*sin(angle)+dz*cos(angle))
        return if(site==Port.OCEAN&&floats)max(water,h) else h
    }
    fun pad(dx:Float=0f,dz:Float=0f)=FlightPad.sample(dx,dz,::sampleLocal)
    fun canLand(p:FlightPad.Result)=p.safe&&!(site==Port.OCEAN&&!floats&&floorHeight(x,z)<water-.05f)
    private fun requestLanding(){
        val p=pad()
        descending=canLand(p)
        if(!descending){
            message=if(site==Port.OCEAN&&!floats&&floorHeight(x,z)<water-.05f)"下方是海面，先展开浮筒" else "坡度或高差过大，请移动到平坦处"
            timeout=3f
        }
    }
    var aboard=false
    var deck=false
    var docking=false
    var altitude=0f
    var descending=false
    var anchored=false
    var floats=false
    var ship=Point(0f,0f)
    val shipRange get()=hypot(x-ship.x,z-ship.z)
    private fun airlock(inward:Boolean){
        deck=!inward;vx=0f;vy=0f;vz=0f;grip=false;held=""
        if(inward){x=-5.8f;y=-.35f;z=.3f;angle=PI.toFloat()/2}
        else{x=0f;y=1.55f;z=0f;angle=1.24f}
    }
    var x=0f; var z=0f; var y=0f; var angle=0f
    var time=0f
    var glide=-1f
    var from=Point(0f,0f)
    var snow=false
    val branches=ArrayDeque<Point>()
    var pocket=false
    var boat=false
    var tide=.18f; var tideStart=tide;var tideTime=1f
    var flood=false
    val water get()=-.88f+1.4f*(1-cos(tide*PI.toFloat()))
    var skip=100f
    var cast=Point(0f,0f)
    var bearing=0f
    var bell=0f
    var vx=0f;var vz=0f;var vy=0f
    var grip=false
    fun pushOff(dx:Float,dy:Float){
        if(!grip||!dx.isFinite()||!dy.isFinite())return
        grip=false
        val pull=hypot(dx,dy)
        val forward=if(pull<.02f)2.6f else 1.9f+pull*3.2f
        val right=if(pull<.02f)0f else -dx*5.5f
        vx=sin(angle)*forward+cos(angle)*right
        vz=-cos(angle)*forward+sin(angle)*right
        vy=if(pull<.02f)0f else dy*4.5f
    }
    var guide=-1f
    var plate=false
    var year=1998
    var wheel=0f
    fun plateInput(key:String){
        if(!plate)return
        val args=key.split(",")
        val a=args.getOrNull(1)?.toFloatOrNull()?.takeIf{it.isFinite()}?:return
        if(args.first()=="底片角"){wheel=a.coerceIn(-180f,180f);return}
        val b=args.getOrNull(2)?.toFloatOrNull()?:return
        val theta=-wheel*.017453293f
        val dx=a*cos(theta)-b*sin(theta)-(if(year==1998)-34 else 42)
        val dy=a*sin(theta)+b*cos(theta)-(if(year==1998)26 else -28)
        if(hypot(dx,dy)<26)mark("黑星轨迹")
    }
    var selected=""
    var spin=0f
    var message=""
    var timeout=0f
    val finds=linkedSetOf<String>()
    val active get()=site==Port.EMBER||site==Port.OCEAN||site==Port.RUIN
    val chamber get()="领航星蝶" in finds
    val high get()=tide>=.5f
    val distance get()=hypot(x,z+84)
    val draft get()=min(hypot(x+6,z+17),hypot(x+11,z+31))
    val cave get()=hypot(x+14,z+44)
    var vein:Point?=null
    var veinId=""
    val dug=linkedSetOf<String>()
    var gems=1
    val gem get()=vein?.let{hypot(x-it.x,z-it.z)}?:Float.POSITIVE_INFINITY
    // V87 nearestGeode. Int overflow matches Math.imul and the signed LCG.
    fun followVein(p:Point){
        if(vein==null||hypot(vein!!.x-p.x,vein!!.z-p.z)>130f){
            val radius=940004.0
            val k=radius/74
            val a=(p.x/74).roundToInt();val b=k.roundToInt();val c=(p.z/74).roundToInt()
            var best=Double.POSITIVE_INFINITY
            pocket=false;vein=null
            for(i in a-2..a+2)for(j in b-2..b+2)for(l in c-2..c+2){
                if(abs(sqrt(i.toDouble()*i+j.toDouble()*j+l.toDouble()*l)-k)>.46)continue
                val id="$i/$j/$l"
                if(id in dug)continue
                var seed=(i*73856093) xor (j*19349663) xor (l*83492791)
                fun jitter():Double{seed=seed*1664525+1013904223;return seed/2147483648.0*.28}
                val u=i+jitter();val h=j+jitter();val v=l+jitter()
                val scale=radius/sqrt(u*u+h*h+v*v)
                val d=hypot(p.x-u*scale,p.z-v*scale)
                if(d<best){best=d;vein=Point((u*scale).toFloat(),(v*scale).toFloat());veinId=id}
            }
        }
        vein?.let{if(hypot(it.x-p.x,it.z-p.z)<=6f)pocket=true}
    }

    val rails=listOf(Point(-4.8f,1.35f,-.95f),Point(-3.1f,-2.6f,1.35f),Point(-2.5f,2.45f,-1.65f),Point(.5f,.4f,2.1f),Point(1.3f,-2.35f,-1.35f),Point(4f,2.05f,.8f),Point(4.9f,-1.55f,1.5f),Point(5.6f,-.95f,-.65f))
    fun pod(i:Int)=Point(-4+i*1.55f+.28f*cos(time+i),cos(i*1.7f)*2.6f+.4f*sin(time+i),sin(i*2.1f)*2.2f+.26f*cos(time+i))
    fun dist(p:Point)=hypot(hypot(x-p.x,z-p.z),y-p.y)
    val reach get()=(0..6).firstOrNull{"种荚${it+1}" !in finds && dist(pod(it))<2.4f}
    fun enter(p:Port){
        site=p;held="";selected="";plate=false;grip=false;guide=-1f;glide=-1f;boat=false;snow=false
        x=0f;z=0f;y=0f;angle=0f;time=0f;bell=0f;skip=100f;timeout=0f
        vx=0f;vz=0f;vy=0f
        aboard=active;docking=false
        deck=p==Port.RUIN;altitude=if(p==Port.EMBER)70f else 55f
        descending=false;anchored=false;floats=p==Port.OCEAN;ship=Point(0f,0f)
        if(deck){z=98f;y=4.25f;altitude=3.33f}
    }
    fun choices()=buildList {
        if(plate){addAll(listOf("闪视切换","离开底片台"));return@buildList}
        if(glide<0f){
            addAll(listOf("向前","向后","往左","往右","左转","右转"))
            if(aboard&&deck){
                add(when{docking->"制停";z<=1f->"登上甲板";else->"穿过库门"});add("星图");return@buildList
            }
            if(aboard){
                if(altitude>0f){
                    add(if(descending)"悬停" else "着陆")
                    add("升高");add("降低")
                    if(site==Port.OCEAN)add(if(floats)"收起浮筒" else "展开浮筒")
                }else{
                    if(site==Port.OCEAN&&floats)add(if(anchored)"起锚" else "抛锚")
                    add("出舱");add("升空")
                }
                add("星图");return@buildList
            }
            if(deck){add("穿过气闸");add("星图");return@buildList}
            if(site!=Port.RUIN&&shipRange<6&&!boat)add("回驾驶舱")
            when(site){
                Port.EMBER->{
                    add(if(snow)"抛出逆雪" else "接住逆雪")
                    if(draft<5&&cave>=11.8f)add("乘热流")
                    if(cave<11.8f)add(if("测风矿物枝" in finds)"轻触矿脉" else "采摘矿枝")
                    if(pocket&&gem<3.8f)add("取下紫晶")
                }
                Port.OCEAN->{
                    add("打水漂");add(if(boat)"靠岸" else "登舟")
                    if(!boat&&tideTime==1f)add(if(flood)"等退潮" else "等涨潮")
                    if(distance<13.5f&&!boat&&!high)add(if("潮汐海珀" in finds)"敲钟" else "拾取海珀")
                }
                Port.RUIN->{
                    add("向上");add("向下");add("返回甲板")
                    if(grip)add("松手推离") else if(rails.any{dist(it)<2.7f})add("抓住扶手")
                    if(reach!=null)add("接住种荚")
                    if(!chamber&&guide<0)add("画引蝶光轨")
                    if(chamber&&dist(Point(9.4f,0f,.1f))<6.2f)add("比对底片")
                }
                else->Unit
            }
        }
        add("星图")
    }
    fun mark(name:String){message=if(finds.add(name))"已收藏 · $name" else "再次触碰 · $name";timeout=3f}
    fun move(f:Float,r:Float,h:Float=0f){
        val dx=sin(angle)*f+cos(angle)*r
        val dz=-cos(angle)*f+sin(angle)*r
        if(aboard&&(altitude<=0f||docking))return
        if(site==Port.RUIN&&!deck){
            if(!grip){vx+=dx*1.4f;vz+=dz*1.4f;vy+=h*1.4f}
        }else{
            val step=if(aboard&&deck)3f else if(aboard)5f else if(boat)4f else 2f
            x=(x+step*dx).coerceIn(-94f,94f);z=(z+step*dz).coerceIn(-142f,46f)
        }
    }
    fun act(key:String){
        timeout=0f
        when(key){
            "向前"->move(1f,0f);"向后"->move(-1f,0f);"往左"->move(0f,-1f);"往右"->move(0f,1f)
            "向上"->move(0f,0f,1f);"向下"->move(0f,0f,-1f)
            "左转"->angle-=PI.toFloat()/8;"右转"->angle+=PI.toFloat()/8
            "穿过库门"->{docking=true;held=""}
            "制停"->docking=false
            "登上甲板"->{aboard=false;airlock(false)}
            "着陆"->requestLanding()
            "悬停"->descending=false
            "升高"->{descending=false;altitude=min(125f,altitude+6)}
            "降低"->{descending=false;altitude=max(1f,altitude-6)}
            "展开浮筒","收起浮筒"->floats=!floats
            "抛锚","起锚"->anchored=!anchored
            "出舱"->{ship=Point(x,z);aboard=false;held="";z-=3.5f}
            "回驾驶舱"->{aboard=true;x=ship.x;z=ship.z;held=""}
            "升空"->{anchored=false;altitude=3.4f}
            "穿过气闸"->airlock(true)
            "返回甲板"->airlock(false)
            "接住逆雪"->snow=true
            "抛出逆雪"->{
                snow=false
                if(branches.size==16)branches.removeFirst()
                branches.add(Point(x+sin(angle)*5.2f,z-cos(angle)*5.2f,time))
                followVein(branches.last())
                message=if(pocket)"裂缝里出现了紫晶 · 矿点距你 ${gem.roundToInt()} 米" else "霜枝指向晶洞"
                timeout=3f
            }
            "取下紫晶"->{if(dug.add(veinId)){gems++;mark("紫晶簇")};vein=null;pocket=false}
            "乘热流"->{glide=0f;from=Point(x,z)}
            "采摘矿枝","轻触矿脉"->mark("测风矿物枝")
            "登舟"->boat=true;"靠岸"->boat=false
            "等涨潮","等退潮"->{tideStart=tide;tideTime=0f;flood=!flood}
            "打水漂"->{skip=0f;cast=Point(x,z);bearing=angle}
            "拾取海珀"->{bell=4f;mark("潮汐海珀")}
            "敲钟"->bell=4f
            "抓住扶手"->{grip=true;vx=0f;vy=0f;vz=0f}
            "松手推离"->pushOff(0f,0f)
            "接住种荚"->reach?.let{mark("种荚${it+1}")}
            "画引蝶光轨"->{guide=0f;from=Point(x,z,y)}
            "比对底片"->{plate=true;year=1998}
            "闪视切换"->year=if(year==1998)2026 else 1998
            "离开底片台"->plate=false
        }
    }
    fun tick(dt:Float){
        time+=dt;timeout-=dt
        if(held.isNotEmpty()&&glide<0&&!plate){
            val speed=if(site==Port.RUIN)dt*1.6f else dt*2.25f
            when(held){
                "向前"->move(speed,0f)
                "向后"->move(-speed,0f)
                "往左"->move(0f,-speed)
                "往右"->move(0f,speed)
                "向上"->move(0f,0f,speed)
                "向下"->move(0f,0f,-speed)
                "左转"->angle-=dt*1.35f
                "右转"->angle+=dt*1.35f
            }
        }
        if(aboard&&deck){
            if(docking){
                x*=exp(-2.2f*dt);angle*=exp(-2f*dt)
                z=max(0f,z-dt*min(16f,2f+.8f*z))
                if(z<=.01f){docking=false;z=0f}
            }else if(z<16&&abs(x)>7){z=16f}
            return
        }
        if(aboard){
            if(descending)requestLanding()
            if(descending){
                altitude=max(0f,altitude-dt*(5+altitude*.55f))
                if(altitude==0f){descending=false;ship=Point(x,z)}
            }
            if(site==Port.OCEAN&&altitude==0f&&floats&&!anchored){
                x=(x+.18f*dt).coerceIn(-94f,94f);angle+=.018f*dt
            }
            return
        }
        if(deck)return
        when(site){
            Port.EMBER->{
                if(draft<2.8f&&cave>14&&glide<0)act("乘热流")
                if(glide>=0){
                    glide=min(1f,glide+dt*.52f)
                    val u=glide*glide*(3-2*glide)
                    x=from.x*(1-u)-10.8f*u;z=from.z*(1-u)-33.4f*u
                    y=5.8f*sin(u*PI.toFloat())
                    if(glide==1f){glide=-1f;y=0f}
                }
            }
            Port.OCEAN->{
                skip+=dt;bell=max(0f,bell-dt);tideTime=min(1f,tideTime+dt*.65f)
                val w=tideTime*tideTime*(3-2*tideTime)
                if(tideTime<1f||tideStart!=.18f||flood)tide=tideStart*(1-w)+(if(flood).92f else .08f)*w
                if(boat&&high&&distance<7.5f&&"穿越钟拱" !in finds){bell=4f;mark("穿越钟拱")}
            }
            Port.RUIN->{
                if(!plate&&!grip){
                    val damp=exp(-.42f*dt)
                    x+=vx*dt;y+=vy*dt;z+=vz*dt
                    vx*=damp;vy*=damp;vz*=damp
                    val r=hypot(hypot(x,y),z)
                    val limit=if(chamber)9.85f else 8.75f
                    if(r>limit){
                        val nx=x/r;val ny=y/r;val nz=z/r
                        x=nx*limit;y=ny*limit;z=nz*limit
                        val impulse=max(0f,nx*vx+ny*vy+nz*vz)*1.25f
                        vx-=nx*impulse;vy-=ny*impulse;vz-=nz*impulse
                    }
                    if(!chamber&&x>6.6f){x=6.6f;vx=0f}
                }
                if(guide>=0){guide+=dt;if(guide>3.2f){guide=-1f;mark("领航星蝶")}}
            }
            else->Unit
        }
    }
    fun prompt():String{
        if(aboard&&deck)return when{
            z<=1f->"停靠完成 · 登上蝶梦庭甲板"
            z>15.5f->"折光庭 · 库门 "+(z-15.5f).toInt()+" 米 · 横向偏移 "+abs(x).roundToInt()+" 米"
            else->"已穿过库门 · 停机坪 "+z.roundToInt()+" 米"
        }
        if(aboard&&timeout>0)return message
        if(aboard)return when{
            altitude>0f->pad().let { p->"离地 ${altitude.roundToInt()} 米 · 坡度 ${(p.degrees*10).roundToInt()/10f}° · "+if(descending)"正在下降" else if(canLand(p))"落点安全" else if(!floats&&site==Port.OCEAN)"检查浮筒和坡度" else "落点不平" }
            anchored->"海锚已固定 · 可以出舱"
            else->"已着陆 · 打开舱门，步行探索"
        }
        if(deck)return "蝶梦庭 · 东翼黄铜气闸通往失重温室"
        if(timeout>0)return message
        if(plate)return if("黑星轨迹" in finds)"黑星移动了 28 年 · 114.8 MHz 巡天浮标外侧" else "闪视切换两张底片，点选移动的黑星。拖动外圈可旋转。"
        fun bearing(tx:Float,tz:Float):String{
            val a=atan2(tx-x,z-tz)-angle
            val b=(atan2(sin(a),cos(a))*57.29578f).roundToInt()
            return (if(abs(b)<12)"正前" else if(b<0)"左${-b}°" else "右$b°")+" · ${hypot(tx-x,tz-z).roundToInt()} 米"
        }
        return when(site){
            Port.EMBER->when{glide>=0->"上升热流 · 正在滑向晶洞";cave<11.8f->"中空火山晶洞 · 触碰风鸣矿脉";pocket->"紫晶簇 "+bearing(vein!!.x,vein!!.z);vein!=null->"霜枝指向矿脉 "+bearing(vein!!.x,vein!!.z);else->"热流 "+bearing(-6f,-17f)+"　晶洞 "+bearing(-14f,-44f)}
            Port.OCEAN->(if(high)"涨潮 · 划入高拱" else "退潮 · 沿石堤步行")+"　钟楼 "+bearing(0f,-84f)
            else->if(grip)"已抓住黄铜杆 · 转向后松手推离" else if(chamber)"观测暗室 "+bearing(8.5f,0f) else "失重温室 · 借扶手推离，画光轨引蝶"
        }
    }
}
