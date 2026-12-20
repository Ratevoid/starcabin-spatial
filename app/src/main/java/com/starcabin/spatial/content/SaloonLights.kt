package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

// Generated from saloon.js by tools/v87/saloonLights.cjs.
internal fun installBarLights(root:Entity){
    fun add(id:Int,x:Float,y:Float,z:Float,color:Color4,power:Float,radius:Float){
        val light=Entity().apply{
            setName("SaloonLight$id")
            components.set(TransformComponent())
            components.set(PointLightComponent(color,power*120f,radius))
        }
        root.addChild(light)
        light.place(Vector3(x,y,z))
    }
    add(0,-2.480000f,2.380000f,1.550000f,Color4(1.000000f,0.764706f,0.509804f,1f),2.120000f,3.420000f)
    add(1,-2.550000f,2.300000f,-0.700000f,Color4(1.000000f,0.800000f,0.541176f,1f),2.250000f,3.300000f)
    add(2,2.650000f,2.420000f,0.880000f,Color4(1.000000f,0.796078f,0.549020f,1f),2.850000f,3.770000f)
    add(3,0.000000f,2.350000f,-1.930000f,Color4(1.000000f,0.811765f,0.572549f,1f),1.540000f,2.980000f)
    add(4,0.000000f,1.050000f,-2.000000f,Color4(1.000000f,0.670588f,0.345098f,1f),0.130000f,1.400000f)
    add(5,0.000000f,2.860000f,-4.320000f,Color4(0.568627f,0.733333f,1.000000f,1f),6.000000f,5.300000f)
    add(6,1.750000f,3.830000f,-7.630000f,Color4(0.772549f,0.850980f,1.000000f,1f),9.000000f,6.000000f)
    add(7,-2.320000f,2.340000f,-7.220000f,Color4(1.000000f,0.862745f,0.658824f,1f),3.550000f,5.000000f)
}
