package com.starcabin.spatial.content

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix as Flip
import android.opengl.*
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import java.nio.*
import kotlin.math.*

/** Render the V87 atmospheric shader and Shanghai skyline into a cube atlas.
 * Each face uses the same view as its physical quad in the spatial scene.
 * There is no movie or recorded image in this renderer. */
internal class EarthV87(private val ctx:Context,parent:Entity){
    private val side=if(android.os.Build.SUPPORTED_ABIS.any{it.startsWith("x86")})448 else 640
    private val material=UnlitMaterial.create(BlendingMode.OPAQUE).apply{
        setCullingMode(MaterialCullingMode.NONE)
        setBaseColor(com.pico.spatial.core.math.Color4(1f,1f,1f,1f))
        setDepthTest(true);setDepthWrite(true);setApplyToneMapping(false)
    }
    // Read the GLES atlas before handing it to the spatial renderer. The emulator's
    // external video sampler did not display frames produced by the EGL window.
    private val pixels=ByteBuffer.allocateDirect(side*side*24)
    private var texture:TextureResource?=null
    private var displayed:android.graphics.Bitmap?=null
    @Volatile private var pending:android.graphics.Bitmap?=null
    private fun publish(){
        if(closed||pending!=null)return
        glReadPixels(0,0,side*3,side*2,GL_RGBA,GL_UNSIGNED_BYTE,pixels)
        pixels.rewind()
        val bitmap=android.graphics.Bitmap.createBitmap(side*3,side*2,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(pixels);pixels.rewind()
        pending=bitmap
    }
    private val faceMatrices=Array(6){FloatArray(16)}
    private val meshes=mutableListOf<MeshResource>()
    private val body=Entity().apply{components.set(TransformComponent());setName("V87Sky")}
    private var loggedPeriod=-99
    private val thread=HandlerThread("StarCabin.Earth")
    private val handler:Handler
    @Volatile var pull=0f
    private var horizon=0
    private var vault=0;private var vaultArray=0;private var vaultCount=0
    @Volatile var driftX=0f
    @Volatile var driftY=0f
    private fun drawVault(t:Float,z:Float){
        if(vault==0){
            vault=program(read("vault.vert"),read("vault.frag"))
            val data=ctx.assets.open("v87/vault.bin").use{it.readBytes()}
            val buffer=ByteBuffer.allocateDirect(data.size);buffer.put(data);buffer.rewind()
            val id=IntArray(1);vaultCount=data.size/20
            glGenVertexArrays(1,id,0);vaultArray=id[0];glBindVertexArray(vaultArray)
            glGenBuffers(1,id,0);glBindBuffer(GL_ARRAY_BUFFER,id[0]);glBufferData(GL_ARRAY_BUFFER,data.size,buffer,GL_STATIC_DRAW)
            glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,false,20,0)
            glEnableVertexAttribArray(1);glVertexAttribPointer(1,2,GL_FLOAT,false,20,12)
            Log.i("StarCabinScene","V87_VAULT_READY $vaultCount")
        }
        glClearColor(0f,0f,0f,1f);glClear(GL_COLOR_BUFFER_BIT);glDisable(GL_DEPTH_TEST)
        glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE)
        glUseProgram(vault);glBindVertexArray(vaultArray)
        glUniform1f(glGetUniformLocation(vault,"clock"),t);glUniform1f(glGetUniformLocation(vault,"depth"),z)
        val a=((t-3.1f)/2.7f).coerceIn(0f,1f)
        glUniform1f(glGetUniformLocation(vault,"fade"),a*a*(3-2*a))
        glUniformMatrix4fv(glGetUniformLocation(vault,"projectionMatrix"),1,false,projection,0)
        for(i in 0..5){
            val mv=faceMatrices[i].clone();Matrix.translateM(mv,0,-driftX,-driftY,z)
            glViewport(i%3*side,i/3*side,side,side)
            glUniformMatrix4fv(glGetUniformLocation(vault,"modelViewMatrix"),1,false,mv,0)
            glDrawArrays(GL_TRIANGLES,0,vaultCount)
        }
        publish()
    }
    private var sky=0;private var city=0;private var citySize=0;private var vao=0
    private var display=EGL_NO_DISPLAY
    private var context=EGL_NO_CONTEXT
    private var surface=EGL_NO_SURFACE
    private val projection=FloatArray(16)
    private val basis=FloatArray(9)
    @Volatile var ready=false; private set
    @Volatile private var busy=true
    @Volatile private var closed=false
    private var lastTime=-1f
    private var lastHeight=-1f
    private var lastPeriod=-1
    init {

        val directions=listOf(intArrayOf(0,0,-1),intArrayOf(1,0,0),intArrayOf(0,0,1),intArrayOf(-1,0,0),intArrayOf(0,1,0),intArrayOf(0,-1,0))
        Matrix.perspectiveM(projection,0,90f,1f,1f,100000f)
        for((i,v) in directions.withIndex()){
            val verts=mutableListOf<Vector3>();val uvs=mutableListOf<Vector2>()
            val view=faceMatrices[i]
            Matrix.setLookAtM(view,0,0f,0f,0f,v[0].toFloat(),v[1].toFloat(),v[2].toFloat(),0f,if(i<4)1f else 0f,v[1].toFloat())
            for((a,b) in listOf(-1 to -1,1 to -1,1 to 1,-1 to 1)){
                fun axis(k:Int)=42f*(view[4*k]*a+view[4*k+1]*b)
                verts.add(Vector3(axis(0),axis(1),axis(2)))
                uvs.add(Vector2((i%3+.5f+a*(.5f-.5f/side))/3f,1f-(i/3+.5f+b*(.5f-.5f/side))/2f))
            }
            val mesh=MeshResource.createWithMeshModel(MeshModel(positions=verts,triangleIndices=listOf(0,1,2,0,2,3),uv0=uvs),
                BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(42.1f,42.1f,42.1f)),"V87Face"+i)
            meshes.add(mesh)
            val face=ModelEntity(mesh,material)
            body.addChild(face)
            face.place(Vector3(42f*v[0],42f*v[1],42f*v[2]))
        }
        body.enabled=false;parent.addChild(body)
        thread.start();handler=Handler(thread.looper)
        handler.post{
            runCatching{initRenderer();render(.08f,0f,0);ready=true;Log.i("StarCabinScene","EARTH_V87_READY $citySize")}
                .onFailure{Log.e("StarCabinScene","EARTH_V87_INIT",it)}
            busy=false
        }
    }
    private fun read(path:String)=ctx.assets.open("v87/$path").bufferedReader().use{it.readText()}
    private fun program(v:String,f:String):Int{
        val p=glCreateProgram()
        for((type,source) in listOf(GL_VERTEX_SHADER to v,GL_FRAGMENT_SHADER to f)){
            val shader=glCreateShader(type);glShaderSource(shader,source);glCompileShader(shader)
            val ok=IntArray(1);glGetShaderiv(shader,GL_COMPILE_STATUS,ok,0)
            check(ok[0]==GL_TRUE){glGetShaderInfoLog(shader)}
            glAttachShader(p,shader);glDeleteShader(shader)
        }
        glLinkProgram(p);val ok=IntArray(1);glGetProgramiv(p,GL_LINK_STATUS,ok,0)
        check(ok[0]==GL_TRUE){glGetProgramInfoLog(p)}
        return p
    }
    private fun initRenderer(){
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY)
        check(eglInitialize(display,null,0,null,0))
        val configs=arrayOfNulls<EGLConfig>(1)
        check(eglChooseConfig(display,intArrayOf(EGL_RENDERABLE_TYPE,0x40,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,16,EGL_NONE),0,configs,0,1,IntArray(1),0))
        context=eglCreateContext(display,configs[0],EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE),0)
        surface=eglCreatePbufferSurface(display,configs[0],intArrayOf(EGL_WIDTH,side*3,EGL_HEIGHT,side*2,EGL_NONE),0)
        check(eglMakeCurrent(display,surface,surface,context)){"EGL "+eglGetError()}
        sky=program("""#version 300 es
            uniform mat4 viewMatrix; uniform mat3 basis; out vec3 ray;
            void main(){
                vec2 uv=vec2(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.);
                ray=basis*(vec3(uv,-1.)*mat3(viewMatrix));gl_Position=vec4(uv,0.,1.);
            }""",read("earth.frag"))
        city=program(read("city.vert"),read("city.frag"))
        val data=ctx.assets.open("v87/city.bin").use{it.readBytes()}
        citySize=data.size/32
        val id=IntArray(1)
        glGenVertexArrays(1,id,0);vao=id[0];glBindVertexArray(vao)
        glGenBuffers(1,id,0);glBindBuffer(GL_ARRAY_BUFFER,id[0])
        glBufferData(GL_ARRAY_BUFFER,data.size,ByteBuffer.allocateDirect(data.size).put(data).apply{rewind()},GL_STATIC_DRAW)
        for((k,name) in listOf("position","facade","tone").withIndex()){
            val loc=glGetAttribLocation(city,name);glEnableVertexAttribArray(loc)
            glVertexAttribPointer(loc,if(k==2)2 else 3,GL_FLOAT,false,32,k*12)
        }
        glBindVertexArray(0)
        glUseProgram(sky)
        val maps=listOf("earthWard" to "shanghai","earthBase" to "global","earthLights" to "glow","earthChina" to "china","earthMetro" to "china-lights","earthBay" to "delta","earthCloud" to "veil2")
        for((i,map) in maps.withIndex()){
            val img=ctx.assets.open("textures/earth/"+map.second+".jpg").use{BitmapFactory.decodeStream(it)}
            val flipped=android.graphics.Bitmap.createBitmap(img,0,0,img.width,img.height,Flip().apply{preScale(1f,-1f)},false)
            img.recycle()
            glGenTextures(1,id,0);glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,id[0])
            GLUtils.texImage2D(GL_TEXTURE_2D,0,flipped,0);flipped.recycle()
            glGenerateMipmap(GL_TEXTURE_2D)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
            glUniform1i(glGetUniformLocation(sky,map.first),i)
        }
        var n=127
        val field=ByteBuffer.allocateDirect(64*64*64)
        repeat(field.capacity()){n=n*1664525+1013904223;field.put((n ushr 24).toByte())}
        field.rewind()
        glGenTextures(1,id,0);glActiveTexture(GL_TEXTURE7);glBindTexture(GL_TEXTURE_3D,id[0])
        glTexImage3D(GL_TEXTURE_3D,0,GL_R8,64,64,64,0,GL_RED,GL_UNSIGNED_BYTE,field)
        glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glUniform1i(glGetUniformLocation(sky,"field"),7)
    }
    private fun drawHorizon(t:Float,age:Float,pull:Float){
        if(horizon==0){
            horizon=program("""#version 300 es
                uniform vec4 pose;
                out vec2 vP;
                void main(){
                    vec2 uv=vec2(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.);
                    float c=cos(pose.w),s=sin(pose.w);
                    vP=mat2(c,-s,s,c)*(185.*uv-pose.xy)/pose.z;
                    gl_Position=vec4(uv,0.,1.);
                }""",read("horizon.frag"))
            val src=ctx.assets.open("v87/orbits.rgba").use{it.readBytes()}
            val buffer=ByteBuffer.allocateDirect(src.size);buffer.put(src);buffer.rewind()
            val id=IntArray(1);glGenTextures(1,id,0);glActiveTexture(GL_TEXTURE8);glBindTexture(GL_TEXTURE_2D,id[0])
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,2048,257,0,GL_RGBA,GL_UNSIGNED_BYTE,buffer)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            glUseProgram(horizon);glUniform1i(glGetUniformLocation(horizon,"orbits"),8)
            Log.i("StarCabinScene","V87_HORIZON_READY")
        }
        val a=(age/8f).coerceIn(0f,1f);val u=a*a*(3-2*a)
        glUseProgram(horizon);glBindVertexArray(0);glDisable(GL_BLEND);glDisable(GL_DEPTH_TEST)
        glClearColor(0f,0f,0f,0f);glClear(GL_COLOR_BUFFER_BIT)
        glUniform1f(glGetUniformLocation(horizon,"uTime"),t)
        glUniform4f(glGetUniformLocation(horizon,"pose"),18*(1-u),17+5*u,142*(.85f+.43f*u+.82f*pull),.14f*u+.21f*pull)
        glViewport(0,0,side,side);glDrawArrays(GL_TRIANGLES,0,3)
        publish()
    }
    private fun render(h:Float,t:Float,period:Int){
        if(period== -2){drawVault(t,h);return}
        if(period<0){drawHorizon(t,h,pull);return}
        val tilt=FloatArray(16);val a=(h/85f).coerceIn(0f,1f);val k=a*a*(3-2*a)
        Matrix.setRotateM(tilt,0,-.14f*k*57.29578f,0f,0f,1f)
        Matrix.rotateM(tilt,0,(-.105f-.34f*k)*57.29578f,1f,0f,0f)
        for(i in 0..8)basis[i]=tilt[i/3*4+i%3]
        glDepthMask(true);glClearColor(0f,0f,0f,0f);glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        for(p in intArrayOf(sky,city)){
            if(p==city&&h>=1.32f)continue
            if(p==sky){glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glBindVertexArray(0)}
            else {glEnable(GL_DEPTH_TEST);glEnable(GL_BLEND);glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glBindVertexArray(vao)}
            glUseProgram(p)
            fun loc(s:String)=glGetUniformLocation(p,s)
            glUniformMatrix4fv(loc("projectionMatrix"),1,false,projection,0)
            glUniformMatrix3fv(loc("basis"),1,false,basis,0)
            glUniform3f(loc("eye"),0f,h,0f);glUniform1f(loc("phase"),period.toFloat())
            glUniform1f(loc("wind"),t);glUniform1f(loc("fade"),1f)
            val y=when(period){0->.26f;1->.015f;else->-.4f};val d=sqrt(1+.29f*.29f+y*y)
            glUniform3f(loc("sunRay"),-.29f/d,y/d,-1f/d)
            for(i in 0..5){
                glViewport(i%3*side,i/3*side,side,side)
                glUniformMatrix4fv(loc("viewMatrix"),1,false,faceMatrices[i],0)
                glDrawArrays(GL_TRIANGLES,0,if(p==sky)3 else citySize)
            }
        }
        if(com.starcabin.spatial.BuildConfig.DEBUG&&lastHeight<0f){
            val sample=ByteBuffer.allocateDirect(4)
            glReadPixels(side/2,side/2,1,1,GL_RGBA,GL_UNSIGNED_BYTE,sample)
            Log.i("StarCabinScene","V87_SKY_PIXEL "+(0..3).map{sample[it].toInt() and 255})
        }
        check(glGetError()==GL_NO_ERROR){"earth drawing"}
        publish()
    }
    fun update(visible:Boolean,h:Float,t:Float,period:Int){
        if(!closed)pending?.let { frame->
            pending=null
            val next=TextureResource.create(frame)
            material.setBaseColorTexture(next)
            texture?.close();texture=next
            displayed?.recycle();displayed=frame
        }
        body.enabled=visible&&ready&&texture!=null
        if(body.enabled)body.scaleTo(if(period<0)4.4f else 1f)
        if(body.enabled&&loggedPeriod!=period){
            if(com.starcabin.spatial.BuildConfig.DEBUG)Log.i("StarCabinScene","V87_FRONT "+displayed?.getPixel(side/2,side/2))
            loggedPeriod=period
            Log.i("StarCabinScene","V87_ATLAS phase=$period enabled="+body.enabled+" faces="+body.getChildren().size)
        }
        if(!visible||busy||closed||!ready||pending!=null)return
        if(period==lastPeriod&&t-lastTime<(if(period>=0&&h==lastHeight).55f else .083f))return
        lastTime=t;lastHeight=h;lastPeriod=period;busy=true
        handler.post{
            if(!closed)runCatching{render(h,t,period)}.onFailure{ready=false;Log.e("StarCabinScene","EARTH_RENDER",it)}
            busy=false
        }
    }
    private var seaProgram=0
    private var bedMap=0
    private var seaTexture:TextureResource?=null
    private var seaFrame:android.graphics.Bitmap?=null
    @Volatile private var nextSea:android.graphics.Bitmap?=null
    private var seaAt=-1f
    private var waterFailed=false
    private val seaMaterial=UnlitMaterial.create(BlendingMode.OPAQUE).apply{
        setCullingMode(MaterialCullingMode.NONE)
        setBaseColor(com.pico.spatial.core.math.Color4(1f,1f,1f,1f))
        setDepthTest(true);setDepthWrite(true);setApplyToneMapping(false)
    }
    private var seaNode:ModelEntity?=null
    fun hideWater(){seaNode?.enabled=false}
    fun ocean(parent:Entity,f:com.starcabin.spatial.model.FieldTrip,eye:Float):Boolean{
        if(closed||waterFailed||!ready)return false
        if(seaNode==null){
            val pos=mutableListOf<Vector3>();val uv=mutableListOf<Vector2>();val idx=mutableListOf<Int>()
            for(j in 0..64)for(i in 0..64){
                val u=i/32f-1;val v=j/32f-1
                fun spread(a:Float)=a*(18f+110f*a*a+480f*a.pow(12))
                pos.add(Vector3(spread(u),0f,spread(v)))
                uv.add(Vector2(i/64f,1f-j/64f))
                if(i<64&&j<64){val a=j*65+i;idx.addAll(listOf(a,a+65,a+1,a+1,a+65,a+66))}
            }
            val mesh=MeshResource.createWithMeshModel(MeshModel(positions=pos,triangleIndices=idx,uv0=uv),
                BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(610f,.4f,610f)),"TidalWater")
            meshes.add(mesh)
            seaNode=ModelEntity(mesh,seaMaterial).also{it.enabled=false;parent.addChild(it)}
        }
        nextSea?.let{frame->
            nextSea=null
            val tex=TextureResource.create(frame)
            seaMaterial.setBaseColorTexture(tex)
            seaTexture?.close();seaTexture=tex
            seaFrame?.recycle();seaFrame=frame
        }
        val x=f.x;val z=f.z;val height=f.water;val t=f.time
        val cast=f.cast;val age=f.skip;val direction=f.bearing
        seaNode?.place(Vector3(0f,height-eye,0f))
        seaNode?.enabled=seaTexture!=null
        if(!busy&&nextSea==null&&(t<seaAt||t-seaAt>.075f)){
            busy=true;seaAt=t
            handler.post{
                if(!closed)runCatching{
                    if(seaProgram==0){
                        seaProgram=program("""#version 300 es
                            void main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.-1.,0.,1.);}
                        """.trimIndent(),read("ocean.frag"))
                        val data=ctx.assets.open("v87/heights.bin").use{it.readBytes()}
                        val half=data.size/2
                        val map=ByteBuffer.allocateDirect(half).order(ByteOrder.nativeOrder()).put(data,half,half)
                        map.rewind()
                        val id=IntArray(1);glGenTextures(1,id,0);bedMap=id[0]
                        glActiveTexture(GL_TEXTURE9);glBindTexture(GL_TEXTURE_2D,bedMap)
                        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST)
                        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST)
                        glTexImage2D(GL_TEXTURE_2D,0,GL_R32F,193,193,0,GL_RED,GL_FLOAT,map)
                        Log.i("StarCabinScene","V87_TIDE_READY")
                    }
                    val p=seaProgram
                    fun loc(name:String)=glGetUniformLocation(p,name)
                    glBindVertexArray(0);glUseProgram(p);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND)
                    glActiveTexture(GL_TEXTURE9);glBindTexture(GL_TEXTURE_2D,bedMap);glUniform1i(loc("bathymetry"),9)
                    glUniform1f(loc("time"),t);glUniform1f(loc("tide"),height)
                    glUniform3f(loc("viewer"),x,eye,z)
                    glUniform3f(loc("sunA"),-.183f,.131f+.021f*sin(t*.02f),-.974f)
                    glUniform3f(loc("sunB"),.167f,.177f+.019f*cos(t*.025f),-.97f)
                    for(i in 0..5){
                        val d=(i+1)*3f
                        glUniform4f(loc("ripples[$i]"),cast.x+sin(direction)*d,cast.z-cos(direction)*d,t-age+d*.1f,1f)
                    }
                    glViewport(0,0,512,512);glDrawArrays(GL_TRIANGLES,0,3)
                    pixels.rewind();glReadPixels(0,0,512,512,GL_RGBA,GL_UNSIGNED_BYTE,pixels);pixels.rewind()
                    nextSea=android.graphics.Bitmap.createBitmap(512,512,android.graphics.Bitmap.Config.ARGB_8888).apply{copyPixelsFromBuffer(pixels)}
                    pixels.rewind();glActiveTexture(GL_TEXTURE0)
                }.onFailure{waterFailed=true;Log.e("StarCabinScene","V87_TIDE_ERROR",it)}
                busy=false
            }
        }
        return seaTexture!=null
    }


    @Volatile private var wakeProgram=0
    private var wakeNode:ModelEntity?=null
    private var wakeTexture:TextureResource?=null
    private var wakeBitmap:android.graphics.Bitmap?=null
    @Volatile private var wakeNext:android.graphics.Bitmap?=null
    private var wakeAt=-1f
    private var wakeBad=false
    private val wakeMat=UnlitMaterial.create(BlendingMode.TRANSPARENT).apply{
        setCullingMode(MaterialCullingMode.NONE)
        setBaseColor(com.pico.spatial.core.math.Color4(1f,1f,1f,1f))
        setDepthTest(true);setDepthWrite(false);setApplyToneMapping(false)
    }
    fun hideVeil(){wakeNode?.enabled=false}
    fun veil(parent:Entity,state:com.starcabin.spatial.model.FlightOptics,t:Float){
        if(!ready||closed||wakeBad)return
        if(!state.visible&&wakeProgram!=0){hideVeil();return}
        if(wakeNode==null){
            val pos=mutableListOf<Vector3>();val uv=mutableListOf<Vector2>();val idx=mutableListOf<Int>()
            for(j in 0..32)for(i in 0..64){
                val a=(i/32f-1)*PI.toFloat();val b=(j/32f-.5f)*PI.toFloat()
                pos.add(Vector3(48*sin(a)*cos(b),48*sin(b),-48*cos(a)*cos(b)))
                uv.add(Vector2(i/64f,1f-j/32f))
                if(i<64&&j<32){val k=j*65+i;idx.addAll(listOf(k,k+65,k+1,k+1,k+65,k+66))}
            }
            val m=MeshResource.createWithMeshModel(MeshModel(positions=pos,triangleIndices=idx,uv0=uv),
                BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(49f,49f,49f)),"TransitVeil")
            meshes.add(m)
            wakeNode=ModelEntity(m,wakeMat).also{it.enabled=false;parent.addChild(it)}
        }
        wakeNext?.let{b->
            wakeNext=null
            val texture=TextureResource.create(b)
            wakeMat.setBaseColorTexture(texture);wakeTexture?.close();wakeTexture=texture
            wakeBitmap?.recycle();wakeBitmap=b
        }
        wakeNode?.enabled=state.visible&&wakeTexture!=null
        if(busy||wakeNext!=null||t-wakeAt<.055f)return
        val dark=state.dark;val pulse=state.flash;val heat=state.hot;val mist=state.mist
        busy=true;wakeAt=t
        handler.post{
            if(!closed)runCatching{
                if(wakeProgram==0){
                    wakeProgram=program("""#version 300 es
                        void main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.-1.,0.,1.);}
                    """.trimIndent(),read("veil.frag"))
                    Log.i("StarCabinScene","V87_VEIL_READY")
                }
                val p=wakeProgram
                glBindVertexArray(0);glUseProgram(p);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND)
                fun u(n:String,v:Float)=glUniform1f(glGetUniformLocation(p,n),v)
                u("clockT",t);u("fold",dark);u("heat",heat);u("cloud",mist);u("pulse",pulse)
                glViewport(0,0,768,384);glDrawArrays(GL_TRIANGLES,0,3)
                pixels.rewind();glReadPixels(0,0,768,384,GL_RGBA,GL_UNSIGNED_BYTE,pixels);pixels.rewind()
                wakeNext=android.graphics.Bitmap.createBitmap(768,384,android.graphics.Bitmap.Config.ARGB_8888).apply{copyPixelsFromBuffer(pixels)}
                pixels.rewind()
            }.onFailure{wakeBad=true;Log.e("StarCabinScene","V87_VEIL_ERROR",it)}
            busy=false
        }
    }
    fun close(){
        wakeNode?.destroy(true);wakeTexture?.close();wakeBitmap?.recycle();wakeNext?.recycle()
        seaNode?.destroy(true);seaTexture?.close();seaFrame?.recycle();nextSea?.recycle()
        closed=true
        handler.post{
            if(display!=EGL_NO_DISPLAY){
                eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
                eglDestroySurface(display,surface);eglDestroyContext(display,context);eglTerminate(display)
            }
            thread.quitSafely()
        }
        body.destroy(true);meshes.forEach{it.close()};texture?.close();pending?.recycle();displayed?.recycle()
    }
}


