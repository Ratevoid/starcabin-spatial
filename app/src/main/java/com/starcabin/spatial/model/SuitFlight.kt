package com.starcabin.spatial.model

import kotlin.math.*

/** A local starboard EVA frame. Tracking and the seated origin never move.
 * The hull, work site, crate and prize share one inverse translation. */
internal class SuitFlight {
    val exit=V(2.12f,.18f,3.55f)
    val shelf=V(4.05f,.16f,-.18f)
    var position=V();private set
    var velocity=V();private set
    var auto=false;private set
    var docked=false;private set
    private var last:V?=null
    private var start=V()
    private var destination=V()
    fun depart(outbound:Boolean){
        start=position
        destination=if(outbound)exit else V()
        velocity=V();auto=false;last=null;docked=false
    }
    fun cross(t:Float){
        val u=t.coerceIn(0f,1f)
        val a=u*u*(3f-2f*u)
        // Clear the side of the pressure shell before travelling aft.
        val sign=1f
        position=start+(destination-start)*a+V(sign*.70f,.34f,sign*-.58f)*sin(PI.toFloat()*a)
        if(u>=1f)position=destination
    }
    val offset get()=shelf-position
    fun approach(){auto=true;last=null;velocity=V()}
    fun tick(seconds:Float,pinch:V?,strength:Float,stow:Boolean){
        val dt=seconds.coerceIn(.001f,.075f)
        val p=pinch?.takeIf{it.x.isFinite() && it.y.isFinite() && it.z.isFinite()}
        if(stow && docked){last=null;velocity=V();return}
        if(p!=null && strength>.71f){
            val prior=last
            if(prior!=null){
                val delta=(prior-p)
                if(delta.length() in .001f.. .13f){
                    auto=false;docked=false
                    velocity=(velocity*.48f+delta.cap(.058f)*(2.7f/dt)).cap(1.6f)
                } else if(!auto)velocity*=exp(-dt*12f)
            }
            last=p
        } else if(p==null || strength<.38f)last=null
        if(auto){
            // Rejoin from the far side via the clear zone above the cabin.
            val goal=if(position.x<1.9f && position.y<2.35f)V(position.x,2.48f,position.z)
                else if(position.x<1.9f)V(2.3f,2.48f,position.z) else shelf
            velocity=(goal-position).cap(.58f)*2.04f
        }
        if(!auto)velocity*=exp(-dt*2.62f)
        position+=velocity*dt
        if(offset.length()<.052f){
            position=shelf;velocity=V();auto=false;docked=true
        }
        // Keep the suit clear of the cockpit and aft fairing. Behind a
        // fingertip pinch, the hull can never be dragged through the head.
        val z=position.z.coerceIn(-6f,9f)
        val x=position.x.coerceIn(-9f,9f)
        val y=position.y.coerceIn(-4f,5f)
        val axis=V(0f,0f,z.coerceIn(-.25f,5.9f))
        val r=V(x,y,z)-axis
        position=if(r.length()<1.85f)axis+if(r.length()>.001f)r*(1.85f/r.length()) else V(x=1.85f)
            else V(x,y,z)
    }
}
