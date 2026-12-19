package com.starcabin.spatial.model

import kotlin.math.*

internal data class GatePinch(val pos:V,val strength:Float)
internal class GateGesture {
    var fixed:DoorPose?=null
        private set
    var preview:DoorPose?=null
        private set
    var blocked=false
        private set
    var hint=""
        private set
    private var held=0
    val active get()=held!=0
    private var lastStamp=-1L
    private var quiet=0
    private var needsOpen=false
    private var lastRoom:GateRoom?=null
    // Suspended poses cannot be grabbed or used for placement. While a new mesh
    // is being built, only the renderer may retain the last confirmed pose.
    private var lastDrawn:DoorPose?=null
    private var confirmedAt=0L
    fun displayPose(now:Long,refreshPending:Boolean):DoorPose? {
        if(refreshPending && suspended!=null && suspended===lastDrawn &&
            now-confirmedAt in 0L..1250L)return lastDrawn
        lastDrawn=if(!active)fixed else null
        confirmedAt=now
        return preview?:fixed
    }
    private var suspended:DoorPose?=null
    val waitingForScan get()=suspended!=null
    private var start=V()
    private var base:DoorPose?=null
    private var startSpan=0f
    private var startYaw=0f
    private var ready=false
    private var adjusted=false

    private fun reset(){
        held=0;quiet=0;preview=null;blocked=false;ready=false
        needsOpen=true
    }
    fun deploy(p:DoorPose,room:GateRoom?):Boolean {
        if(active||fixed!=null)return false
        val result=room?.solve(p)?:return false
        fixed=result;suspended=null;lastRoom=room
        adjusted=hypot(p.center.x-result.center.x,p.center.z-result.center.z)>.015f
        hint=if(adjusted)"已避让并固定" else "星门已打开"
        return true
    }
    fun closeDoor(){lastDrawn=null;suspended=null;fixed=null;reset();needsOpen=false;hint=""}
    fun suspendInput(){
        lastDrawn=null
        if(active)reset()
        hint=""
    }
    private fun move(p:DoorPose,room:GateRoom?){
        val safe=room?.solve(p)
        preview=safe?:p
        blocked=safe==null
        adjusted=safe!=null && hypot(p.center.x-safe.center.x,p.center.z-safe.center.z)>.015f
        hint=when {
            room==null -> "请允许空间数据并扫视地面"
            blocked -> "附近放不下，请移到开阔处"
            adjusted -> "已避让 · 松手固定"
            else -> "松手固定"
        }
    }
    fun step(stamp:Long,eye:V,left:GatePinch?,right:GatePinch?,room:GateRoom?){
        if(lastRoom!==room){
            lastRoom=room
            (fixed?:suspended)?.let { old ->
                val checked=room?.solve(old,false)
                if(checked==null || abs(checked.center.y-old.center.y)>.065f){
                    if(active)reset()
                    fixed=null
                    suspended=old
                    hint="正在复核门前空间"
                }else{
                    fixed=old
                    suspended=null
                }
            }
            if(active&&ready)preview?.let{move(it,room)}
        }
        if(stamp==lastStamp)return
        val gap=stamp-lastStamp
        lastStamp=stamp
        if(active && gap>160L){reset();hint="跟踪中断 · 请松开再抓";return}
        if(active && ((held and 1!=0 && left==null)||(held and 2!=0 && right==null))){
            reset();hint="手部跟踪中断 · 请松开再抓";return
        }
        val l=left?.pos;val r=right?.pos
        val a=left?.strength?:0f;val b=right?.strength?:0f
        if(needsOpen){
            if((left!=null||right!=null)&&a<.30f&&b<.30f)needsOpen=false
            return
        }
        val pair=l!=null&&r!=null&&a>.74f&&b>.74f
        val span=if(l!=null&&r!=null)hypot(r.x-l.x,r.z-l.z) else 0f
        val yaw=if(l!=null&&r!=null)atan2(l.z-r.z,r.x-l.x) else 0f
        val mid=if(l!=null&&r!=null)(l+r)*.5f else V()
        val old=fixed?:return
        if(!active){
                val mask=(if(l!=null&&a>.74f&&old.rim(eye,l))1 else 0) or
                    (if(r!=null&&b>.74f&&old.rim(eye,r))2 else 0)
                if(mask==0)return
                held=mask;ready=true
                start=when(held){1->l!!;2->r!!;else->mid}
                startSpan=span;startYaw=yaw;base=old
        }
        val released=(held and 1==0||a<.30f)&&(held and 2==0||b<.30f)
        if(released){
            if(++quiet<2)return
            if(ready&&!blocked&&preview!=null&&room?.solve(preview!!,false)!=null){
                fixed=preview;hint=if(adjusted)"已避让并固定 · 抓环边调整" else "已固定 · 抓环边调整"
            }else hint=if(fixed!=null)"已恢复原位" else "请换到空处，重新按扣"
            reset();needsOpen=false;return
        }
        quiet=0
        // Keep the last two-hand solution while the two pinch releases arrive out of phase.
        if((held and 1!=0&&a<.30f)||(held and 2!=0&&b<.30f))return
        run {
            val current=preview?:old
            if(held!=3&&pair&&span>.15f&&current.rim(eye,if(held==1)r!! else l!!)){
                held=3;start=mid;startSpan=span;startYaw=yaw;base=current
            }
            val delta=when(held){1->l!!;2->r!!;else->mid}-start
            val p=base!!
            val dw=if(held==3)(span-startSpan)*2.6f else 0f
            move(p.copy(center=p.center+V(delta.x,0f,delta.z)*2.65f,
                width=(p.width+dw).coerceIn(1.1f,2.3f),
                height=(p.height+delta.y*1.5f).coerceIn(1.85f,2.48f),
                yaw=if(held==3)p.yaw+yaw-startYaw else p.yaw),room)
        }
    }
}
