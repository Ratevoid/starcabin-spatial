package com.starcabin.spatial.model

import kotlin.math.*

// Mirrors terrain.mjs readPad and the ship-frame offsets of landing-scan.js.
internal object FlightPad {
    val feet=listOf(-1.15f to -1f,1.15f to -1f,-1.15f to 2f,1.15f to 2f,-1.15f to 5.4f,1.15f to 5.4f,0f to 3f,2.36f to .31f)
    data class Result(val h:Float,val degrees:Float,val range:Float){
        val safe get()=degrees<=8f&&range<.74f
    }
    fun sample(x:Float,z:Float,ground:(Float,Float)->Float):Result {
        val h=ground(x,z)
        var low=Float.POSITIVE_INFINITY;var top=Float.NEGATIVE_INFINITY;var slope=0f
        for((dx,dz) in feet){
            val y=ground(x+dx,z+dz)
            low=min(low,y);top=max(top,y)
            slope=max(slope,abs(y-h)/hypot(dx,dz))
        }
        return Result(h,atan(max(slope,(top-low)/6.4f))*57.29578f,top-low)
    }
}

internal class FlightOptics {
    var dark=0f;private set
    var flash=0f;private set
    var hot=0f;private set
    var mist=0f;private set
    val exposure get()=1.04f-.80f*dark+.14f*hot+.16f*mist+.2f*flash
    val visible get()=dark+flash+hot+mist>.001f
    private var release=1f
    private var peak=0f
    private fun curve(value:Float,a:Float,b:Float):Float{
        val t=((value-a)/(b-a)).coerceIn(0f,1f)
        return t*t*(3-2*t)
    }
    fun step(dt:Float,drive:Float,h:Float,speed:Float){
        val heat=curve(h,4500f,17500f)*(1-curve(h,52000f,98000f))*curve(speed,550f,3500f)
        val cloud=curve(h,680f,3800f)*(1-curve(h,7500f,18000f))*curve(speed,35f,450f)
        val k=1-exp(-4*dt)
        peak=max(peak,drive)
        dark=curve(drive,.12f,.77f)
        if(peak>.7f&&drive<.57f&&release>=1f){release=0f;peak=0f}
        release=min(1f,release+min(dt,.125f)*.58f)
        flash=if(release<1f)sin(PI.toFloat()*release).pow(4) else 0f
        hot+=k*(heat-hot);mist+=k*(cloud-mist)
    }
    fun reset(){dark=0f;flash=0f;mist=0f;hot=0f;release=1f;peak=0f}
}

// V87 earth-launch.js, height in km. 0 day, 1 dusk, 2 night.
internal class LaunchLight {
    var stars=1f; private set
    var spaceMix=1f; private set
    var sun=1f; private set
    var fill=.44f; private set
    var tint=-1; private set
    fun frame(height:Float,period:Int){
        val h=((height-.08f)/84.92f).coerceIn(0f,1f)
        fun curve(a:Float,b:Float):Float{
            val t=((h-a)/(b-a)).coerceIn(0f,1f)
            return t*t*(3f-2f*t)
        }
        spaceMix=curve(.28f,.92f)
        stars=((if(period==2).24f else 0f)+curve(.20f,.84f)).coerceAtMost(1f)
        sun=if(period==2).44f+.56f*spaceMix else 1.05f
        val base=when(period){0->.78f;1->.58f;else->.38f}
        fill=base+(.44f-base)*spaceMix
        tint=if(spaceMix<.7f)period else -1
    }
}

// Acquire only on a fresh pinch near the handle. Tracking loss releases it.
internal class CockpitGrip {
    var held=false; private set
    var steer=0f;private set
    var tilt=0f;private set
    var travel=0f;private set
    private fun center(){steer=0f;tilt=0f;travel=0f}
    private var down=false
    private var cooldown=0f
    private var x0=0f;private var y0=0f;private var z0=0f
    fun release(){center();held=false;down=false;cooldown=0f}
    // After a hand disappears, require an observed open hand before reacquiring.
    fun trackingLost(){center();held=false;down=true;cooldown=0f}
    fun sample(dt:Float,strength:Float,x:Float,y:Float,z:Float,throttle:Boolean):String?{
        if(!x.isFinite()||!y.isFinite()||!z.isFinite()||!strength.isFinite()){trackingLost();return null}
        if(strength<.38f){release();return null}
        if(!down&&strength>.72f){
            down=true
            if(x*x+y*y+z*z<.136f*.136f){held=true;x0=x;y0=y;z0=z}
        }
        if(!held)return null
        if(x*x+y*y+z*z>.36f*.36f){trackingLost();return null}
        // Map 85 px stick deflection and .26 viewport throttle travel to desk metres.
        if(throttle)travel=(-(z-z0)/.1404f).coerceIn(-1f,1f)
        else {
            steer=((x-x0)/.085f).coerceIn(-1f,1f)
            tilt=((y-y0)/.085f).coerceIn(-1f,1f)
        }
        cooldown-=dt
        if(cooldown>0f)return null
        val dx=x-x0;val dy=y-y0;val dz=z-z0
        val key=when{
            throttle&&dz<-.035f->"推进"
            throttle&&dz>.035f->"制动"
            throttle->null
            abs(dx)>.028f&&abs(dx)>=abs(dy)->if(dx>0f)"向右" else "向左"
            abs(dy)>.028f->if(dy>0f)"上升" else "下降"
            else->null
        }
        if(key!=null)cooldown=.12f
        return key
    }
}
