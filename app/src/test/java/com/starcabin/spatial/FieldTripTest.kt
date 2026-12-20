package com.starcabin.spatial

import com.starcabin.spatial.model.Expedition
import com.starcabin.spatial.model.Expedition.Port
import org.junit.Assert.*
import org.junit.Test

class FieldTripTest {
    private val s=Expedition()
    private val f=s.trip
    private fun use(key:String){assertTrue("$key in ${s.view()}",key in s.view().controls);s.act(key)}
    @Test fun pushUsesDragDirectionAndRejectsStaleInputs(){
        s.enter(Port.RUIN);use("穿过库门");repeat(260){s.fly(.05f)}
        use("登上甲板");use("穿过气闸");use("抓住扶手")
        val id=s.epoch
        s.act("推离,NaN,0");assertTrue(f.grip)
        s.act("推离,0.3,0.4")
        assertFalse(f.grip);assertEquals(3.5f,f.vx,.001f);assertEquals(-1.65f,f.vz,.001f);assertEquals(1.8f,f.vy,.001f)
        s.act("推离,-1,0",id);assertEquals(-1.65f,f.vz,.001f)
    }
    private fun seconds(n:Int){repeat(60*n){s.fly(1f/60)}}
    @Test fun updraftAndCabinet(){
        s.enter(Port.EMBER);use("着陆");repeat(120){s.fly(.05f)};use("出舱");s.act("采摘矿枝");assertTrue(f.finds.isEmpty())
        repeat(3){use("往左")};repeat(6){use("向前")}
        s.fly(.5f);assertTrue(f.y>1f);assertFalse("采摘矿枝" in s.view().controls)
        seconds(2);assertEquals(0f,f.y,0f);use("采摘矿枝");use("轻触矿脉")
        assertEquals(1,f.finds.size);use("星图");use("生活舱");use("收藏柜");use("转动藏品")
        assertEquals(45f,f.spin,0f);use("收好");assertTrue(f.selected.isBlank())
    }
    @Test fun bothTides(){
        s.enter(Port.OCEAN);use("着陆");repeat(120){s.fly(.05f)};use("出舱");use("等涨潮");seconds(4);use("登舟");repeat(20){use("向前")};seconds(1)
        assertTrue("穿越钟拱" in f.finds);assertFalse("拾取海珀" in s.view().controls)
        use("靠岸");use("等退潮");seconds(4);use("拾取海珀");use("敲钟")
        assertEquals(2,f.finds.size);assertEquals(2,s.discoveries)
    }
    @Test fun comparatorUsesRotatedHitTest(){
        s.enter(Port.RUIN);use("穿过库门");repeat(260){s.fly(.05f)};use("登上甲板");use("穿过气闸");use("画引蝶光轨");seconds(4)
        assertTrue(f.chamber);assertEquals(0,s.discoveries)
        f.x=5f;use("比对底片");s.act("底片角,90");s.act("底片点,-34,26")
        assertEquals(0,s.discoveries);s.act("底片点,-26,-34");assertEquals(4,s.discoveries)
        use("离开底片台");use("星图");assertFalse(f.active)
    }
    @Test fun stalePickAndInitialCabinet(){
        s.enter(Port.HOME);assertEquals(listOf("星笼镂金球","紫晶簇"),s.collection);assertTrue("收藏柜" in s.view().controls);use("星图");use("余烬星");use("着陆");seconds(6);use("出舱")
        val epoch=s.epoch;use("接住逆雪");s.act("抛出逆雪",epoch);assertTrue(f.snow)
        use("星图");use("双星海");use("着陆");repeat(120){s.fly(.05f)};use("出舱");s.act("取下紫晶");assertTrue(f.finds.isEmpty())
    }
    @Test fun transactionAndDisplayRoundTrip(){
        s.enter(Port.SHOP)
        use("卖星笼 85");use("卖紫晶 70")
        assertTrue(s.collection.isEmpty())
        assertEquals(305,s.coins)
        use("鱼缸 65");use("珊瑚 65");use("星仪 110")
        assertEquals(65,s.coins)
        s.enter(Port.HOME)
        use("收藏柜");use("撤下陈列");use("转动藏品")
        s.act("转角,15")
        assertEquals(60f,f.spin,0f)
        val fresh=Expedition()
        fresh.loadInventory(s.inventory())
        assertEquals(s.inventory(),fresh.inventory())
        assertTrue(fresh.upgraded)
        assertFalse("黄铜浑天星仪" in fresh.displayed)
        assertEquals(listOf("黄铜浑天星仪"),fresh.collection)
        assertEquals(0,fresh.discoveries)
    }
    @Test fun openWaterRequiresPontoonsAndReleaseStopsMotion(){
        f.floorHeight={_,_->-3f}
        s.enter(Port.OCEAN)
        use("收起浮筒");use("着陆");seconds(7)
        assertTrue(f.altitude>0)
        use("展开浮筒");use("着陆");seconds(7)
        use("抛锚")
        val origin=f.x;seconds(3);assertEquals(origin,f.x,0f)
        use("出舱")
        val stamp=s.epoch
        s.act("按住向前",stamp);seconds(2)
        s.act("停止移动",stamp-1)
        val z=f.z;assertTrue(z< -10);seconds(1);assertEquals(z,f.z,0f)
        assertFalse("回驾驶舱" in s.view().controls)
    }
    @Test fun geodeDoesNotRegrowAfterReload(){
        f.followVein(com.starcabin.spatial.model.FieldTrip.Point(-5.2f,0f))
        assertTrue(f.pocket)
        assertEquals(-9.05134f,f.vein!!.x,.001f)
        val id=f.veinId
        val restored=Expedition().trip
        restored.dug.add(id)
        restored.followVein(com.starcabin.spatial.model.FieldTrip.Point(-5.2f,0f))
        assertNotEquals(id,restored.veinId)
        assertFalse(restored.pocket)
    }

}
