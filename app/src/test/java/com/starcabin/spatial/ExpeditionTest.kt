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
        use("余烬星");use("进入冰窟");use("拂去积雪");use("取下紫晶")
        assertEquals("wormholeAlert",heard.last());use("黑洞虫洞")
        repeat(3){use("熔断锁扣 ${it+1}/3")};use("机械臂归位");fly()
        assertTrue(s.escaped);assertEquals("silverSaved",heard.last())
        use("捧起银绒");s.fly(8.5f);use("继续冒险");use("投喂");use("星图");use("异星酒吧");use("诺亚-烷")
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
        use("双星海");use("放下探灯");use("跟随光群");use("穿过钟拱")
        use("戴森遗迹");use("靠近裂缝");use("校准机械臂");use("撑开裂缝")
        assertFalse(s.signal);s.act("黑洞虫洞");assertEquals(Port.MAP,s.port)
        s.rescue();s.open();listen();use("生活舱");use("星图")
        assertEquals(1,heard.count{it=="wormholeAlert"})
    }
    @Test fun missedRingRecoveryAndNoIdleWin(){
        s.open();use("星环竞速")
        repeat(200){s.fly(.1f)};assertEquals(0,s.progress)
        use("推进");repeat(55){s.fly(.1f)}
        assertEquals(1,s.misses);assertEquals(1,s.progress);assertFalse(s.thrust)
        fly(30);val coins=s.coins;repeat(200){s.fly(.1f)};assertEquals(coins,s.coins)
    }
    @Test fun cleanPodiumAndNoRepeatReward(){
        s.enter(Port.RACE);listen();use("推进")
        var last=-1
        repeat(1800){
            if(s.flying && s.progress!=last){
                val goal=s.gates[s.progress].x;last=s.progress
                repeat((abs(goal-s.x)/4).roundToInt()){use(if(goal>s.x)"向右" else "向左")}
            }
            s.fly(1f/90)
        }
        assertEquals(0,s.misses);assertEquals(1,s.rank);assertTrue(s.trophy);assertEquals(330,s.coins)
    }
}
