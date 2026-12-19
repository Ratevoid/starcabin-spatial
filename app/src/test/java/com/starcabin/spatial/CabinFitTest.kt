package com.starcabin.spatial

import com.starcabin.spatial.model.*
import java.io.File
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class CabinFitTest {
    private val eye=V(0f,1.20f,0f)
    private fun panel(p:V,yaw:Float,x:Float,z:Float,w:Float,d:Float):List<V>{
        fun v(a:Float,b:Float)=p+CabinFit.turn(V(a,0f,b),yaw)
        val a=v(x,z);val b=v(x+w,z);val c=v(x+w,z+d);val e=v(x,z+d)
        return listOf(a,b,c,a,c,e)
    }
    private fun table(w:Float=1.26f,d:Float=.72f,yaw:Float=0f,dx:Float=0f,id:String="A",cut:Boolean=false):CabinPlane{
        val c=V(dx,.76f,0f)+CabinFit.turn(V(z=-.59f),yaw)
        val mesh=if(!cut)panel(c,yaw,-w/2,-d/2,w,d) else
            panel(c,yaw,-w/2,-d/2,w*.65f,d)+panel(c,yaw,.15f*w,-d/2,w*.35f,d*.5f)
        return CabinPlane(id,"TABLE",c,w,d,yaw,mesh)
    }
    private fun room(w:Float,d:Float,h:Float,front:Float,slant:Float=0f):List<CabinPlane>{
        val mid=V(0f,h/2,d/2-front)
        return listOf(
            CabinPlane("L","WALL",mid+V(-w/2),d,h,90f),
            CabinPlane("R","WALL",mid+V(w/2),d,h,90f+slant),
            CabinPlane("F","WALL",V(0f,h/2,-front),w,h),
            CabinPlane("B","WALL",V(0f,h/2,d-front),w,h),
            CabinPlane("C","CEILING",V(0f,h,mid.z),w,d)
        )
    }
    private val door=CabinPlane("D","DOOR",V(0f,1f,-1.8f),.88f,2f)
    @Test fun selectionDoesNotDependOnTrackingOrder(){
        val both=listOf(table(dx=.13f,id="B"),table(),table(.6f))
        assertEquals("A",CabinFit.solve(eye,both).table?.id)
        assertEquals(CabinFit.solve(eye,both),CabinFit.solve(eye,both.reversed()))
        assertNull(CabinFit.solve(eye,listOf(table().copy(p=V(Float.NaN)))).table)
    }
    @Test fun rejectUnsupportedSurface(){
        for(t in listOf(table(.55f,.35f),table(cut=true),table(yaw=48f),table(dx=.64f),
            table().copy(p=V(0f,.38f,-.59f),mesh=emptyList()),table().copy(p=V(z=-1.2f,y=.76f),mesh=emptyList()))){
            assertNull(CabinFit.solve(eye,listOf(t)).table)
        }
    }
    @Test fun scanOriginMayMoveAndAxesMaySwap(){
        val moved=V(2.5f,.34f,7.1f)
        val t=table(yaw=24f)
        val alt=t.copy(p=t.p+moved,width=t.depth,depth=t.width,yaw=114f,mesh=t.mesh.map{it+moved})
        val fit=CabinFit.solve(eye+moved,listOf(alt))
        assertEquals("A",fit.table?.id)
        assertEquals(24f,fit.yaw,.001f)
        assertTrue((fit.p-alt.p).length()<.0001f)
        val fb=CabinFit.solve(eye+moved,emptyList())
        assertTrue((fb.p-eye-moved-V(0f,-.41f,-.59f)).length()<.0001f)
    }
    @Test fun doorwayAndLowCeiling(){
        val walls=room(2.2f,3f,2.2f,1.8f)
        val a=CabinFit.solve(eye,walls+door)
        assertTrue(a.warnings.any{"门" in it})
        assertFalse(CabinFit.solve(eye,walls+door.copy(p=V(3f,1f,-1.8f))).warnings.any{"门" in it})
        assertTrue(a.frameX<.5f && a.frameY<.6f)
        assertTrue(a.frameY*1.05f+a.headerRise+.8f+.04f<=2.2f-a.p.y+.001f)
        assertTrue(CabinFit.solve(eye,room(2.2f,3f,2.2f,1.8f,14f)).frameX<a.frameX)
    }
    @Test fun narrowedGlassMatchesCutAndFurnitureStaysPut(){
        val a=CabinFit.solve(eye,room(2.2f,3f,2.4f,1.8f))
        val scan=RoomProjection(eye,0f,a.p+V(WakeSequence.X,0f,WakeSequence.Z),true,a.frameX,a.frameY)
        fun wall(x:Float)=listOf(V(x,1.31f,a.p.z-1.56f),V(x+.08f,1.34f,a.p.z-1.56f),V(x,1.48f,a.p.z-1.56f))
        fun emit(t:List<V>,tag:String)=scan.face(t[0],t[1],t[2],tag)
        emit(wall(.1f),"WALL")
        assertEquals(0,scan.triangles)
        emit(wall(1f),"WALL")
        assertEquals(1,scan.triangles)
        for(tag in listOf("DOOR","OPENING","STAIRWAY","HUMAN","UNKNOWN"))emit(wall(1f),tag)
        assertEquals(1,scan.triangles)
        for(tag in listOf("SOFA","BED","TABLE","CABINET")){
            val h=RoomProjection(eye,0f,a.p,true)
            val t=wall(.3f)
            h.face(t[0],t[1],t[2],tag);h.fitHull()
            assertEquals(t,h.slices.values.flatten().map{it.p})
        }
    }

    @Test fun shortenHeaderStrokeBeforeShrinkingGlass(){
        val p=CabinFit.solve(eye,room(3.1f,3.4f,2.12f,2.244f)+table())
        assertTrue(p.frameY>.46f && p.headerRise<.03f)
        assertTrue(p.warnings.isEmpty())
        val wide=CabinFit.solve(eye,room(5f,5f,3.4f,3f)+table())
        assertEquals(.47f,wide.headerRise,.001f)
        assertEquals(1f,wide.frameY,.001f)
    }

    @Test fun exportNativeScenarios(){
        val out=File("build/reports/room32.tsv")
        out.parentFile!!.mkdirs()
        var locks=0;var count=0
        out.bufferedWriter().use{f->
            f.appendLine("case\tw\td\th\tfront\tslant\ttables\tchosen\tx\ty\tz\tyaw\tfx\tfy\trise\treach\tnote")
            val names=listOf("书房","客厅","斜墙卧室","多人餐桌","小茶几","无桌沙发区","正对门口","L 形缺角桌","低矮阁楼","无扫描","大客厅小桌","贴墙书桌")
            for(i in names.indices){
                val w=listOf(2.15f,4.6f,3.2f,5.8f,2.9f,3.6f,3.8f,3.4f,3.1f,0f,6f,2.8f)[i]
                val d=listOf(2.8f,4.8f,3.9f,5.2f,3.6f,3.9f,3.8f,3.65f,3.4f,0f,5.4f,2.4f)[i]
                val h=if(i==8)2.12f else 2.75f
                val front=if(i==6)1.8f else if(i==11).94f else d*.66f
                val slant=if(i==2)14f else 0f
                val walls=if(i==9)emptyList() else room(w,d,h,front,slant)
                val tables=when(i){
                    2->listOf(table(yaw=22f))
                    3->listOf(table(dx=1.72f,id="B"),table(1.65f,.82f,dx=.16f))
                    4->listOf(table(.76f,.44f).copy(p=V(0f,.41f,-.59f),mesh=emptyList()))
                    5,9->emptyList()
                    7->listOf(table(cut=true))
                    10->listOf(table(.85f,.55f))
                    11->listOf(table(1.24f,.68f))
                    else->listOf(table())
                }
                val expected=i !in listOf(4,5,7,9,10)
                fun record(name:String,ts:List<CabinPlane>,width:Float=w,depth:Float=d,ceil:Float=h,fw:Float=front,angle:Float=slant){
                    val planes=if(name=="自选")room(width,depth,ceil,fw) else walls
                    val p=CabinFit.solve(eye,planes+ts+if(name=="正对门口")listOf(door) else emptyList())
                    if(name!="自选")assertEquals(name,expected,p.table!=null)
                    assertTrue(p.reach in .36f.. .64f)
                    if(p.table!=null){
                        locks++
                        for(x in listOf(-.577f,.577f))for(z in listOf(-.312f,.312f)){
                            val v=CabinFit.turn(p.p+CabinFit.turn(V(x,0f,z),p.yaw)-p.table.p,-p.table.yaw)
                            assertTrue(abs(v.x)<p.table.width/2 && abs(v.z)<p.table.depth/2)
                        }
                    }
                    if(name=="自选"){
                        assertTrue(p.frameX*2.25f+.04f<=width/2+.001f)
                        assertEquals(ts[0].width>=1.18f && ts[0].depth>=.66f && abs(ts[0].yaw)<=35f,p.table!=null)
                    }
                    val row=ts.joinToString(";"){"${it.id},${it.p.x},${it.p.z},${it.width},${it.depth},${it.yaw},${it.p.y}"}
                    f.appendLine(listOf(name,width,depth,ceil,fw,angle,row,p.table?.id?:"-",p.p.x,p.p.y,p.p.z,p.yaw,p.frameX,p.frameY,p.headerRise,p.reach,p.note).joinToString("\t"))
                    count++
                }
                record(names[i],tables)
                if(i==0)for(rw in listOf(2f,2.6f,3.2f,4.6f,6f))
                    for(tw in listOf(.8f,1.1f,1.2f,1.4f,1.6f))
                        for(td in listOf(.55f,.7f,.85f))
                            for(ay in listOf(-40f,-20f,0f,20f,40f))
                                record("自选",listOf(table(tw,td,ay)),rw,3.6f,2.65f,2.38f,0f)
            }
        }
        assertEquals(387,count)
        assertEquals(97,locks)
    }
}
