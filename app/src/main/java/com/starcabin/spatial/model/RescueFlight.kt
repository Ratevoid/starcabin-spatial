package com.starcabin.spatial.model

/** Guided native first flight. User actions are never inferred from elapsed time. */
internal class RescueFlight {
    companion object {const val CALL_TEXT="首航 · 两个声音\n启动推进，靠近中继站"}
    enum class Leg { CALL, APPROACH, SIGNAL, JUMP, ORBIT, DESCENT, LANDED, OUT, BEACON, RELEASE, WATCH, DOOR, CARRY, HOME, DOCK, ONLINE, FREE }
    var leg=Leg.CALL; private set
    var seconds=0f; private set
    private fun enter(next:Leg){leg=next;seconds=0f}
    // Only actions the current phase can actually consume belong on the flight panel.
    val panelAction:String? get()=if(seconds<.35f)null else when(leg){
        Leg.SIGNAL -> "跟随坐标跃迁"
        Leg.ORBIT -> "辅助降落"
        Leg.LANDED -> "下船探索"
        Leg.CARRY -> if(seconds>1.4f)"带银绒回家" else null
        Leg.DOCK -> "轻轻放下"
        Leg.ONLINE -> if(seconds>3f)"继续航行" else null
        else -> null
    }
    fun act() {
        if(seconds<.35f)return
        when(leg){
            Leg.CALL -> enter(Leg.APPROACH)
            Leg.SIGNAL -> enter(Leg.JUMP)
            Leg.ORBIT -> enter(Leg.DESCENT)
            Leg.LANDED -> enter(Leg.OUT)
            Leg.BEACON -> enter(Leg.RELEASE)
            Leg.DOOR -> enter(Leg.CARRY)
            Leg.CARRY -> if(seconds>1.4f)enter(Leg.HOME)
            Leg.DOCK -> enter(Leg.ONLINE)
            Leg.ONLINE -> if(seconds>3f)enter(Leg.FREE)
            else -> Unit
        }
    }
    fun tick(dt:Float,open:Boolean,speaking:Boolean=false) {
        if(!dt.isFinite()||dt<=0f)return
        seconds+=dt.coerceAtMost(1f)
        // Movement continues during a line, but a timed cut must not interrupt it.
        if(speaking)return
        when(leg){
            Leg.APPROACH -> if(seconds>=6f)enter(Leg.SIGNAL)
            Leg.JUMP -> if(seconds>=5f)enter(Leg.ORBIT)
            Leg.DESCENT -> if(seconds>=6f)enter(Leg.LANDED)
            Leg.OUT -> if(seconds>=4.5f)enter(Leg.BEACON)
            Leg.RELEASE -> if(seconds>=2.5f)enter(Leg.WATCH)
            Leg.WATCH -> if(open)enter(Leg.DOOR)
            Leg.DOOR -> if(!open)enter(Leg.WATCH)
            Leg.HOME -> if(seconds>=4.5f)enter(Leg.DOCK)
            else -> Unit
        }
    }
    val distance get()=when(leg){
        Leg.OUT -> WakeSequence.ramp(seconds,0f,4.5f)
        Leg.HOME -> 1f-WakeSequence.ramp(seconds,0f,4.5f)
        in Leg.BEACON..Leg.CARRY -> 1f
        else -> 0f
    }
    val line get()=when(leg){
        Leg.CALL -> CALL_TEXT
        Leg.APPROACH -> if(seconds<3f)"保持航向" else "94.2 MHz · 未知信号"
        Leg.SIGNAL -> "救生舱自动呼救，后面有个声音慢了半拍\n点击跟随坐标跃迁"
        Leg.JUMP -> "航向 · 欧罗巴"
        Leg.ORBIT -> "已捕获信号 · 点击开始辅助降落"
        Leg.DESCENT -> "冰原接近 · 正在减速"
        Leg.LANDED -> "起落架已承重 · 点击下船"
        Leg.OUT -> "声音来自残骸下方"
        Leg.BEACON -> "是它在学电台的声音 · 轻触银绒"
        Leg.RELEASE -> "它推来一枚星盘"
        Leg.WATCH -> "抬起左腕 · 右手食指按月牙扣"
        Leg.DOOR -> "门开了 · 双手靠拢接住银绒"
        Leg.CARRY -> "点击带它穿过星门"
        Leg.HOME -> "生活舱就在前面"
        Leg.DOCK -> "点击轻轻放下"
        Leg.ONLINE -> "它睡着了 · 继续航行"
        Leg.FREE -> ""
    }
}