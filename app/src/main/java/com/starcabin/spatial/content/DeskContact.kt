package com.starcabin.spatial.content

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.starcabin.spatial.model.*
import kotlin.math.*

/** Desk-local contact shadows. A shadow has no parentage to the hand or
 * to the prop: it stays horizontal when the cup is rolled or lifted. */
internal class DeskContact(private val deck:Entity, private val mask:TextureResource, bloom:TextureResource?) {
    private val plane=MeshResource.createWithMeshModel(
        MeshModel(positions=listOf(Vector3(-.5f,0f,-.5f),Vector3(-.5f,0f,.5f),
            Vector3(.5f,0f,.5f),Vector3(.5f,0f,-.5f)),
            triangleIndices=listOf(0,1,2,0,2,3),
            uv0=listOf(Vector2(0f,0f),Vector2(0f,1f),Vector2(1f,1f),Vector2(1f,0f))),
        BoundingBox(center=Vector3(0f,0f,0f),halfExtent=Vector3(.5f,.005f,.5f)), "DeskPenumbra")
    private inner class Pad(id:String,val width:Float,val depth:Float,val density:Float) {
        val mat=UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setApplyToneMapping(false)
            setDepthTest(true)
            setDepthWrite(false)
            setBaseColorTexture(mask)
        }
        val node=ModelEntity(plane,mat).apply {setName("Contact_$id");enabled=false;deck.addChild(this)}
        var last:V?=null
        var angle=Float.NaN
        var lastTop=Float.NaN
        var bounds=V()
        var alpha=-1f
        fun hide() { if(last!=null){node.enabled=false;last=null} }
        fun update(p:V,yaw:Float,top:Float,hw:Float,hd:Float) {
            val lift=max(0f,p.y-top)
            if(lift>.165f){ hide();return }
            if(last==p && yaw==angle && lastTop==top && hw==bounds.x && hd==bounds.z)return
            lastTop=top
            bounds=V(hw,0f,hd)
            val expansion=1f+lift*5.8f
            val x=p.x-.016f-lift*.28f
            val z=p.z+.012f+lift*.11f
            // Fade at the lip, including on a real calibrated desk.
            val edge=min((hw-abs(x))/(width*.27f),(hd-abs(z))/(depth*.25f)).coerceIn(0f,1f)
            val a=density*edge*exp(-lift*25f)
            if(a<.024f){hide();return}
            if(abs(alpha-a)>.002f){
                mat.setBaseColor(Color4(.005f,.003f,.007f,a));alpha=a
            }
            node.place(Vector3(x,top,z))
            node.scaleVec(width*expansion,1f,depth*expansion)
            node.rotEuler(0f,yaw,0f)
            if(last==null)node.enabled=true
            last=p;angle=yaw
        }
    }
    // The spill stays in the deck plane. Limit it to the calibrated desk.
    private inner class Spill(tex:TextureResource,id:String,colour:Color4) {
        private val mat=UnlitMaterial.create(BlendingMode.ADD).apply {
            setCullingMode(MaterialCullingMode.NONE)
            setDepthTest(true)
            setDepthWrite(false)
            setApplyToneMapping(false)
            setBaseColorTexture(tex)
            setBaseColor(colour)
        }
        private val node=ModelEntity(plane,mat).apply {
            setName("Bounce_$id");enabled=false;deck.addChild(this)
        }
        private var last:V?=null
        private var bounds=V()
        fun show(p:V?,hw:Float,hd:Float,diameter:Float) {
            if(p==null || p.y>.27f) {
                if(last!=null){node.enabled=false;last=null}
                return
            }
            if(last==p && bounds.x==hw && bounds.z==hd)return
            val z=p.z+.045f
            val k=(1f-max(p.y,0f)*3.5f).coerceIn(0f,1f)
            val w=min(diameter,2.25f*(hw-abs(p.x)))
            val d=min(diameter,2.25f*(hd-abs(z)))
            node.enabled=w>.05f && d>.05f
            if(node.selfEnabled){
                node.place(Vector3(p.x,.00147f,z))
                node.scaleVec(w*k,1f,d*k)
            }
            bounds=V(hw,0f,hd)
            last=p
        }
    }
    private val heat=bloom?.let{Spill(it,"Flame",Color4(.72f,.256f,.042f,.72f))}
    private val lens=bloom?.let{Spill(it,"Orrery",Color4(.389f,.197f,.062f,.55f))}
    private val projector=Pad("Projector",.258f,.243f,.94f)
    private val foot=V(0f,0f,-.225f)
    private val mats=mutableMapOf<Piece,Pad>()
    private fun forProp(p:Piece)=when(p.id){
        "Radio" -> Pad(p.id,.453f,.266f,.97f)
        "Mug" -> Pad(p.id,.202f,.181f,.94f)
        "Lantern" -> Pad(p.id,.242f,.228f,.93f)
        "Notes","Manual" -> Pad(p.id,.207f,.236f,.68f)
        else -> Pad(p.id,p.radius*3.34f,p.radius*2.87f,.79f)
    }
    fun tick(d:DeskDynamics,bound:Set<Piece>,show:Boolean,projecting:Boolean,lit:Boolean) {
        val hw=d.halfWidth
        val hd=d.halfDepth
        heat?.show(if(show && lit && d.lamp.live)d.lamp.p else null,hw,hd,.472f)
        lens?.show(if(show && projecting)foot else null,hw,hd,.377f)
        if(show && projecting)projector.update(foot,0f,.0019f,hw,hd) else projector.hide()
        for(p in bound) {
            if(!show || !p.live){mats[p]?.hide();continue}
            val top=if(p==d.mug && abs(p.p.x-d.mat.p.x)<.035f && abs(p.p.z-d.mat.p.z)<.035f) .00965f else .0019f
            mats.getOrPut(p){forProp(p)}.update(p.p,p.yaw,top,hw,hd)
        }
    }
}

