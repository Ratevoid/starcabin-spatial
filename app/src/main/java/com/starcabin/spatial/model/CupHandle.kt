package com.starcabin.spatial.model

import kotlin.math.*
import com.starcabin.spatial.model.PilotAnatomy.Rotation

/** Coordinates in the actual Interact_Mug mesh. The loop is a D in the XY plane.
 * Right fingers enter from -Z. For the other hand reflect through the loop plane.
 * Both position and orientation are composed before going from the desk to the stage. */
internal object CupHandle {
    private const val rad = .01745329252f
    private fun axis(a:Float,axis:Int): Rotation {
        val h=a*rad*.5f
        val t=sin(h)
        return Rotation(if(axis==0)t else 0f,if(axis==1)t else 0f,if(axis==2)t else 0f,cos(h))
    }
    private operator fun Rotation.times(b:Rotation)=Rotation(
        w*b.x+x*b.w+y*b.z-z*b.y,w*b.y+y*b.w+z*b.x-x*b.z,
        w*b.z+z*b.w+x*b.y-y*b.x,w*b.w-x*b.x-y*b.y-z*b.z)
    private fun cross(u:V,v:V)=V(u.y*v.z-u.z*v.y,u.z*v.x-u.x*v.z,u.x*v.y-u.y*v.x)
    fun rotate(q:Rotation,v:V): V {
        val n=V(q.x,q.y,q.z)
        val t=cross(n,v)*2f
        return v+t*q.w+cross(n,t)
    }
    fun orientation(a:Piece)=axis(a.yaw,1)*axis(a.tilt,0)*axis(a.roll,2)
    fun yaw(degrees:Float)=axis(degrees,1)
    private val grasp=V(.071f,.078f,.001278f)
    fun anchor(side:Int,precision:Boolean)=if(precision)
        V(.064f,.089f,.001278f+(if(side==0)-.016f else .016f)) else grasp
    fun index(a:Piece)=a.p+rotate(orientation(a),grasp)
    fun distance(a:Piece,hand:V):Float {
        val q=orientation(a)
        val p=rotate(Rotation(-q.x,-q.y,-q.z,q.w),hand-a.p)
        val stem=p-V(.080f,p.y.coerceIn(.044f,.081f),grasp.z)
        val bridge=p-V(p.x.coerceIn(.048f,.076f),.089f,grasp.z)
        return min(stem.length(),bridge.length())
    }
    private fun clampAngle(degrees:Float)=((degrees%360f)+540f)%360f-180f
    private fun smooth(x:Float):Float {val a=x.coerceIn(0f,1f);return a*a*(3f-2f*a)}
    /** Keep the handle under the user's pinch as the wrist turns. The original
     * coaster contact is retained until a lift, and restored on a return. */
    fun follow(a:Piece,h:Grip,dt:Float) {
        val travel=h.pos-a.hold.pos
        val yaw0=a.angle
        val turn=clampAngle(h.turn-a.hold.turn).coerceIn(-110f,110f)
        val normal=if(a.side==0)-166f else -14f
        val delta=clampAngle(normal-yaw0)
        val handOff=if(abs(delta)>92f)delta else 0f
        val align=smooth(a.age/.245f)
        val nextYaw=yaw0+handOff*align+turn+travel.x*24f
        val lift=smooth((travel.y+.005f)/.070f)
        // The table carries the cup until liftoff. The apparent weight rises
        // under upward acceleration, eases during descent and on touchdown.
        val supported=smooth((a.origin.y+travel.y-.009f)/.056f)
        val previousSpeed=a.liftSpeed
        a.liftSpeed+=(a.velocity.y-previousSpeed)*(1f-exp(-13f*dt))
        val acceleration=((a.liftSpeed-previousSpeed)/dt).coerceIn(-5.3f,6f)
        val squeeze=smooth((h.amount-.38f)/.59f)
        val effort=(.46f+.351f*squeeze+.048f*acceleration+
            .12f*abs(h.roll-a.hold.roll).coerceAtMost(45f)/45f).coerceIn(.2f,1f)
        val target=supported*effort
        val rate=if(target>a.bearing) 18f else 11f
        a.bearing=(a.bearing+(target-a.bearing)*(1f-exp(-rate*dt))).coerceIn(0f,supported)
        val prev=a.p
        val before=a.yaw
        a.yaw+=clampAngle(nextYaw-a.yaw)*(1f-exp(-34f*dt))
        a.spin=(clampAngle(a.yaw-before)/dt).coerceIn(-80f,80f)
        a.roll=clampAngle(h.roll-a.hold.roll).coerceIn(-57f,57f)*lift+3.8f*a.bearing
        a.tilt=(-travel.z*28f).coerceIn(-14f,16f)*lift
        val base=a.origin+travel
        val contact=anchor(a.side,a.hold.precision)
        val initial=rotate(yaw(yaw0+handOff*align),contact)
        val correction=(a.hold.pos-a.origin-initial).cap(.101f)
        val pivot=initial-rotate(orientation(a),contact)
        val goal=base+(pivot+correction)*lift
        // With a tracked wrist the load moves directly with the measured
        // pinch. Do not introduce another low-pass filter after tracking.
        a.p=if(h.wrist!=null) base+(h.pos-rotate(orientation(a),contact)-base)*lift
            else prev+(goal-prev)*(1f-exp(-41f*dt))
        a.velocity=a.velocity*.63f+((a.p-prev)*(1f/dt)).cap(1.55f)*.37f
    }
    // Surveyed in millimetres on the right glove. Knuckles move independently
    // between the supported and loaded grips. The lower cuff clears the table
    // before the heel of the hand rotates down. Mirror only in the handle plane.
    private val landing=listOf(
        V(140.0f,54.0f,90.0f),
        V(111.0f,83.0f,61.0f), V(86.0f,103.0f,41.0f), V(65.5f,107.5f,21.0f), V(58.5f,101.5199966f,-0.65f),
        V(113.0f,74.0f,11.0f), V(85.0f,72.8000031f,-24.2999992f), V(61.5f,72.8000031f,-14.0f), V(54.0f,70.0f,6.6999998f),
        V(114.0f,52.0f,10.0f), V(84.0f,51.4000015f,-26.2000008f), V(57.5f,51.5999985f,-13.0f), V(54.7999992f,50.0f,8.6000004f),
        V(110.0f,29.6000004f,14.0f), V(85.0f,26.0f,-19.7999992f), V(64.5f,21.7999992f,-10.0f), V(62.5f,20.2000008f,8.1999998f),
        V(105.0f,11.3000002f,23.0f), V(95.0f,8.8999996f,-9.0f), V(79.1999969f,8.3999996f,-14.3999996f), V(73.0f,8.8000002f,2.2f)
    )
    private val loaded=listOf(
        V(123.0f,39.0f,87.0f),
        V(108.0f,76.0f,62.0f), V(90.0f,102.8000031f,42.0f), V(71.0f,108.9499969f,24.0f), V(62.0f,99.25f,-2.5999999f),
        V(109.0f,77.0f,12.0f), V(85.8600006f,73.0f,-24.8400002f), V(59.5f,72.4000015f,-13.0f), V(63.7999992f,72.1999969f,11.1000004f),
        V(111.0f,54.5f,8.0f), V(82.0f,51.0f,-25.3999996f), V(57.4000015f,50.9000015f,-11.5f), V(62.6500015f,51.5999985f,12.5f),
        V(108.0f,32.0f,10.0f), V(82.0f,26.6000004f,-19.7999992f), V(60.0f,22.5f,-7.6999998f), V(65.0f,20.7000008f,11.0f),
        V(105.0f,13.0f,11.0f), V(90.0f,8.3999996f,-13.5f), V(73.0f,8.3999996f,-6.0f), V(77.0f,10.3999996f,10.0f)
    )
    // Compression along local pad axes, with a small spread into the free axes.
    private val compressed=listOf(
        V(1.0f,1.0f,1.0f),
        V(1.0f,1.0f,1.0f), V(1.01f,1.0f,0.98f), V(0.89f,1.035f,0.95f), V(0.83f,1.05f,0.92f),
        V(1.013f,1.0f,0.965f), V(1.015f,1.0f,0.946f), V(1.005f,1.035f,0.858f), V(0.99f,1.045f,0.852f),
        V(1.013f,1.0f,0.965f), V(1.015f,1.0f,0.946f), V(1.005f,1.035f,0.858f), V(0.99f,1.045f,0.852f),
        V(0.996f,1.0f,1.01f), V(0.97f,1.0f,1.02f), V(0.864f,1.01f,1.04f), V(0.88f,1.0f,1.06f),
        V(0.974f,1.0f,1.0f), V(0.974f,1.0f,1.0f), V(0.974f,1.0f,1.0f), V(0.974f,1.0f,1.0f)
    )
    private val unit=V(1f,1f,1f)
    data class Frame(val center:V,val rotation:Rotation,val side:Int,val weight:Float=0f,val precision:Boolean=false) {
        fun nodes(relax:Float):List<V?> {
            val result=MutableList<V?>(26){null}
            val sign=if(side==0)-1f else 1f
            for ((i,id) in PilotAnatomy.anchors.withIndex()){
                val p=landing[i]+(loaded[i]-landing[i])*weight
                val local=V(p.x,p.y,p.z*sign+1.278f)*.001f
                // Hook the two inner digits first, oppose the thumb and finish
                // with the two supports. Reverse this sequence on release.
                val phase=when(id){
                    in 7..10 -> smooth((relax-.32f)/.68f)
                    in 12..15 -> smooth((relax-.21f)/.79f)
                    in 2..5 -> smooth((relax-.13f)/.77f)
                    in 17..20 -> smooth(relax/.83f)
                    else -> smooth(relax/.65f)
                }
                val bend=when(id){
                    5 -> V(.014f,.018f,.013f*sign)
                    4 -> V(.008f,.015f,.008f*sign)
                    3 -> V(.004f,.007f,.004f*sign)
                    10,15 -> V(-.003f,0f,-.037f*sign)
                    20,25 -> V(.017f,0f,-.027f*sign)
                    9,14,19,24 -> V(.007f,0f,-.014f*sign)
                    8,13,18,23 -> V(.005f,0f,-.005f*sign)
                    else -> V()
                }
                result[id]=center+rotate(rotation,local+bend*phase)
            }
            return result
        }
        fun pose(relax:Float):PilotAnatomy.Pose? {
            val p=PilotAnatomy.solve(side==0,nodes(relax),conform=true)?:return null
            if(weight<=0f)return p
            val pad=weight*(1f-smooth(relax))
            val bones=p.bones.toMutableMap()
            for((i,id) in PilotAnatomy.anchors.withIndex()){
                bones[id]=bones.getValue(id).copy(size=unit+(compressed[i]-unit)*pad)
            }
            return p.copy(bones=bones)
        }
    }
    fun frame(a:Piece,origin:V,deskHeading:Float)=Frame(
        origin+rotate(yaw(deskHeading),a.p),yaw(deskHeading)*orientation(a),a.side,a.bearing,a.hold.precision)
    class Transition {
        private var previous:Frame?=null
        private var blend=0f
        val active get()=previous!=null
        fun clear(){previous=null;blend=0f}
        fun apply(left:Boolean,real:PilotAnatomy.Pose,frame:Frame?,dt:Float):PilotAnatomy.Pose {
            if(frame!=null && frame.side==(if(left)0 else 1))previous=frame
            val last=previous?:return real
            val closing=frame==last
            blend=(blend+dt*(if(closing)5.4f else -6.4f)).coerceIn(0f,1f)
            if(blend<=0f){clear();return real}
            // Clear the eye before the wrist starts retreating. Reversing
            // the slow closing phase here would drag the cup along the hand.
            val withdraw=if(closing).56f else .294f
            val relax=((1f-blend)/withdraw).coerceIn(0f,1f)
            val pose=last.pose(relax)?:return real
            return PilotAnatomy.mix(real,pose,smooth(blend/.61f))
        }
    }
}

