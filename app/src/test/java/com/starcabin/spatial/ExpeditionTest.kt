package com.starcabin.spatial

import com.starcabin.spatial.model.*
import com.starcabin.spatial.model.Expedition.Port
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.*

class ExpeditionTest {
    private val s=Expedition()
    private val heard=mutableListOf<String>()
    init{s.emit={heard.add(it)}}
    @Test fun previewDoesNotGrantProgress(){
        use("星潮观演")
        repeat(1300){s.tickSpeech(.05f,false);s.fly(.05f)}
        assertEquals("星舱枕梦",s.view().title)
        assertEquals(listOf("wormholeBlackout","silverSaved","silverRest"),heard)
        use("继续冒险")
        assertEquals(Port.MAP,s.port)
        assertFalse(s.escaped||s.rested||s.crew||s.preview)
    }
    @Test fun barTradingPlaysBothLinesBeforeShop(){
        use("异星酒吧");use("奇物交易")
        assertEquals(listOf("barWelcome","basalt1","basalt2"),heard)
        assertEquals(Port.SHOP,s.port)
    }
    @Test fun barScrapAndReturn(){
        use("异星酒吧");use("碎星打捞")
        assertEquals(Port.SCRAP,s.port)
        use("星图");use("异星酒吧");use("返回驾驶舱")
        assertTrue(s.leave)
    }
    private fun listen(){
        repeat(800){
            if(!s.talking)return
            assertTrue(s.view().line.isNotBlank())
            assertTrue(s.view().controls.isEmpty())
            s.tickSpeech(.05f,false)
        }
        fail("stalled "+s.current)
    }
    private fun use(key:String){
        assertTrue("$key missing in "+s.view(),key in s.view().controls)
        s.act(key);listen()
    }
    private fun fly(hz:Int=60){
        repeat(10000){
            if(!s.flying){listen();return}
            val g=s.gates[s.progress]
            if(s.recovery==0f){
                if(abs(g.x-s.x)>2.1f)use(if(g.x>s.x)"向右" else "向左")
                if(abs(g.y-s.y)>2.1f)use(if(g.y>s.y)"上升" else "下降")
                repeat(hz){s.fly(1f/hz)}
                if(s.flying&&!s.thrust && s.recovery==0f && abs(g.x-s.x)<3 && abs(g.y-s.y)<3)use("推进")
            }else s.fly(1f/hz)
        }
        fail("flight stalled")
    }
    @Test fun completeRun(){
        // The two wake prompts are dispatched by the wake switch, before RescueFlight.
        val engine=File("src/main/java/com/starcabin/spatial/audio/CabinSoundEngine.kt").readText()
        assertTrue(engine.contains("\"wakeTip\" else \"wakeVoice\""))
        for(leg in RescueFlight.Leg.entries){
            s.legSpeech(leg);listen()
            if(leg==RescueFlight.Leg.CALL){
                s.open();use("异星酒吧");use("诺亚-烷");assertEquals("early3",heard.last())
                use("星图");use("返回驾驶舱")
            }
        }
        s.rescue();s.open()
        use("碎星打捞");use("瞄准残骸");use("激光切割");use("收回奇物");use("星图")
        use("异星酒吧");use("科拉-弦");use("拿铁 15");use("极光特调 25")
        use("砾脉");use("卖出奇物");use("鱼缸 65");use("回酒吧")
        use("诺亚-烷");assertEquals("methane3",heard.last());use("风棘");use("去竞速");fly()
        assertEquals(8,s.progress);assertTrue(s.rank in 1..4)
        use("星图");assertFalse(s.signal)
        use("余烬星");use("着陆");repeat(120){s.fly(.05f)};use("出舱");repeat(2){use("向后")};repeat(4){use("左转")};use("接住逆雪");use("抛出逆雪");repeat(4){use("向前")};use("取下紫晶");use("星图")
        assertEquals("wormholeAlert",heard.last());use("黑洞虫洞")
        repeat(2){use("熔断锁扣 ${it+1}/2")};use("机械臂归位");repeat(20){s.fly(.1f)};listen();fly()
        assertTrue(s.escaped);assertEquals("silverSaved",heard.last())
        use("捧起银绒");s.fly(8.5f);use("继续冒险");use("投喂")
        val route=s.route
        assertTrue(4 in route&&5 in route)
        use("重看星迹");assertEquals(0f,s.trailTime,0f)
        s.fly(.5f);assertTrue(s.trailTime>0)
        use("收起驾驶台");assertTrue(s.folded)
        assertEquals(listOf("重新展开星舱"),s.view().controls)
        use("重新展开星舱");assertFalse(s.folded)
        use("继续远航");assertEquals(Port.MAP,s.port);assertEquals(route,s.route)
        use("异星酒吧");use("诺亚-烷")
        assertEquals(listOf("after1","after2","after3"),heard.takeLast(3))
        assertEquals(voiceBook.keys,heard.toSet()+setOf("wakeVoice","wakeTip"))
        assertEquals(56,voiceBook.size)
        for(id in voiceBook.keys)assertTrue(id,File("src/main/assets/audio/libtv/$id.ogg").length()>1000)
    }
    @Test fun noSkipOrDoubleSpend(){
        s.open();use("异星酒吧")
        val stamp=s.epoch
        repeat(12){s.act("拿铁 15",stamp)}
        repeat(43){s.tickSpeech(.05f,true)}
        assertEquals("latte1",s.current)
        listen();s.act("拿铁 15",stamp)
        assertEquals(135,s.coins);assertEquals(listOf("latte1","latte2","latte3"),heard.takeLast(3))
        repeat(6){use("极光特调 25")};assertEquals(10,s.coins)
        val n=heard.size;use("拿铁 15");assertEquals(n,heard.size)
    }
    @Test fun twoDiscoveriesRequireCrewAndOnlyOneAlert(){
        s.open()
        use("双星海");use("着陆");repeat(120){s.fly(.05f)};use("出舱");use("打水漂");repeat(37){use("向前")};use("拾取海珀");use("星图")
        use("戴森遗迹");use("穿过库门");repeat(260){s.fly(.05f)};use("登上甲板");use("穿过气闸");use("抓住扶手");use("松手推离");use("画引蝶光轨");repeat(40){s.fly(.1f)};use("向前");use("向前");repeat(20){s.fly(.1f)};use("比对底片");use("闪视切换");s.act("底片点,42,-28");use("离开底片台");use("星图")
        assertFalse(s.signal);s.act("黑洞虫洞");assertEquals(Port.MAP,s.port)
        s.rescue();s.open();listen();use("生活舱");use("星图")
        assertEquals(1,heard.count{it=="wormholeAlert"})
    }
    @Test fun originalCanyonAndNoIdleWin(){
        s.open();use("星环竞速")
        repeat(200){s.fly(.1f)};assertEquals(0,s.progress)
        assertEquals(-12f,s.z,0f)
        assertEquals(92f,s.gates[2].x,0f)
        use("推进");repeat(4){s.fly(.1f)}
        assertEquals(1,s.progress);assertTrue(s.boost>2f)
        repeat(70){s.fly(.1f)};assertEquals(4,s.rank)
        val coins=s.coins;repeat(200){s.fly(.1f)};assertEquals(coins,s.coins)
    }
    @Test fun tunnelMissAndRecovery(){
        s.enter(Port.DARK);listen();use("推进")
        repeat(50){s.fly(.1f)}
        assertEquals(1,s.progress);assertEquals(1,s.misses);assertFalse(s.thrust)
        assertEquals(22f,s.z,.001f)
        fly(30);assertTrue(s.escaped)
    }
    @Test fun cleanPodiumAndNoRepeatReward(){
        s.enter(Port.RACE);listen();use("推进")
        repeat(1800){s.fly(1f/90)}
        assertEquals(0,s.misses);assertEquals(1,s.rank);assertTrue(s.trophy);assertEquals(330,s.coins)
    }
}
