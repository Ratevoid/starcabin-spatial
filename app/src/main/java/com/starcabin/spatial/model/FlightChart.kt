package com.starcabin.spatial.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sign

/** A ship-relative chair. Only the geometry follows a turn, never the tracked head. */
internal data class Swivel(val angle:Float,val travel:Float)
internal fun swivel(headYaw:Float):Swivel {
    val wrapped=((headYaw%360f+540f)%360f)-180f
    val t=((abs(wrapped)-24f)/36f).coerceIn(0f,1f)
    return Swivel(sign(wrapped)*(abs(wrapped)-46f).coerceAtLeast(0f)*180f/134f,.212f*t*t*(3-2*t))
}
internal data class ChartPlan(val source:SectorId,val target:SectorId?=null)
internal enum class Drive { PIN, CRUISE, WARP, NORMAL, RELEASE, BRAKE, ORBIT, SURFACE_PICK }
internal data class NavigationOrder(val drive:Drive,val target:SectorId?)
internal fun CabinState.canPlot()=mode==CabinMode.SPACE_CRUISE && explorationMode==ExplorationMode.IN_COCKPIT &&
    !exteriorView && !warpActive && !transmitting && !hauling && fix.landing?.canLeave!=false

/** Shared by the three-dimensional orrery, compact panel and detached OS window. */
internal object FlightChart {
    private val trim=java.util.concurrent.atomic.AtomicReference(SpacePoint())
    fun setJets(v:SpacePoint=SpacePoint()){trim.set(v)}
    fun readJets()=trim.get()
    private val pending=java.util.concurrent.atomic.AtomicReference<NavigationOrder?>()
    fun order(drive:Drive,target:SectorId?=null){
        close()
        pending.set(NavigationOrder(drive,target))
    }
    fun poll():NavigationOrder?=pending.getAndSet(null)
    private val state=MutableStateFlow<ChartPlan?>(null)
    val plan=state.asStateFlow()
    @Synchronized fun show(s:CabinState){
        if(s.canPlot() && state.value?.source!=s.sector)state.value=ChartPlan(s.sector)
    }
    @Synchronized fun close(){state.value=null}
    @Synchronized fun preview(to:SectorId){
        val p=state.value?:return
        state.value=p.copy(target=to.takeUnless{it==p.target})
    }
    @Synchronized fun take(s:CabinState):SectorId? {
        val p=state.value?:return null
        val dest=p.target?:return null
        state.value=null
        return dest.takeIf {s.canPlot() && p.source==s.sector}
    }
}
/** Merely opening a chart at high throttle must never launch the ship. */
internal class ChartThrottle {
    private var previous:ChartPlan?=null
    private var last=0f
    fun crossing(p:ChartPlan?,value:Float):Boolean {
        val pushed=p?.target!=null && p==previous && last<.749f && value>=.749f
        previous=p;last=value
        return pushed
    }
}
