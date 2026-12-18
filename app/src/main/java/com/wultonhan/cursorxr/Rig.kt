package com.wultonhan.cursorxr

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.*

private const val CREAM=0xfff2d9
private const val PORCELAIN=0xf4f8ff
private const val BRASS=0xffba54
private const val INK=0x213353
private const val TIMBER=0x8c543d

private fun Solid.toMesh(name:String,glazed:Boolean=false):MeshResource {
    fun Pt.v()=Vector3(x,y,z)
    val uv=if(glazed){
        val y0=vertices.minOf{it.y}
        val height=(vertices.maxOf{it.y}-y0).coerceAtLeast(.001f)
        vertices.map{p->
            val r=hypot(p.x,p.z)
            Vector2(if(r<.001f).5f else .5f+.493f*p.x/r,.018f+.964f*(p.y-y0)/height)
        }
    }else emptyList()
    return MeshResource.createWithMeshModel(MeshModel(vertices.map{it.v()},triangles,normals=normals.map{it.v()},uv0=uv),name=name)
}

private fun Entity.aroundY(a:Float) {tr.setQuaternion(Quat(0f,sin(a/2),0f,cos(a/2)))}
private fun Entity.aroundZ(a:Float) {tr.setQuaternion(Quat(0f,0f,sin(a/2),cos(a/2)))}
private fun Shapes.turn(parent:Entity,key:String,rgb:Int,vararg profile:Pair<Float,Float>,lit:Boolean=true)=
    with(this) {
        parent.child().form(mesh("lathe-$key") {
            lathe(profile.map{Section(it.first,it.second)}).toMesh(key,lit)
        },if(lit)porcelain(rgb,ribbed=false) else flat(rgb))
    }
private fun Shapes.oval(parent:Entity,x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,rgb:Int,lit:Boolean=true)=
    with(this) {
        parent.child(x,y,z).form(mesh("orb"){MeshResource.createSphere(.5f)},if(lit)enamel(rgb) else flat(rgb))
            .apply{ tr.setScaleVector(Vector3(w,h,d)) }
    }

/** Only the movable children need a frame callback. Static parts never leave the local model frame. */
internal class Rig {
    private var rotor:Entity?=null
    private var spinningPot:Entity?=null
    private var flame:Entity?=null
    private var last=-1L
    private var position=0f
    private var intensity=0f
    fun pottery(art:Shapes,parent:Entity,item:Item)=with(art) {
        val body=parent.child()
        spinningPot=body
        // Do not put arbitrary user-drawn geometry in the permanent mesh cache.
        val shell=vessel(item.profile).toMesh("Vessel-"+java.lang.System.nanoTime(),true)
        body.child().form(shell,porcelain(item.color))
        val bands=mesh("gilt"){ MeshResource.createTorus(.5f,.468f) }
        val curve=Meridian(item.profile)
        val accent=if(item.color in listOf(0xEFB64D,0xFFD151,0xFF8F46))0x315578 else BRASS
        for(h in floatArrayOf(0f,.044f,.93f,1f)){
            val y=.014f+h*(VASE_HEIGHT-.026f)
            val width=curve.radius(h)*2+.01f
            body.child(0f,y,0f).form(bands,enamel(accent)).tr.setScaleVector(
                Vector3(width,if(h==0f || h==1f).5f else .25f,width))
        }
        // An asymmetric, inlaid leaf motif gives the turntable an identifiable front.
        for(i in -1..1){
            val strip=body.child()
            strip.aroundY(i*.18f)
            val h=.42f-abs(i)*.045f
            val angle=i*-.55f
            val r=curve.radius(h)
            if(abs(curve.radius(h+.04f)-r)<.04f && abs(curve.radius(h-.04f)-r)<.04f)
                oval(strip,0f,.014f+h*(VASE_HEIGHT-.026f),r-.016f,.039f,.093f,.044f,accent).aroundZ(angle)
        }
    }

    fun rocket(art:Shapes,parent:Entity,rgb:Int)=with(art) {
        val ship=parent.child()
        turn(ship,"bell",INK,.06f to 0f,.06f to .182f,.078f to .184f,.246f to .13f,.25f to 0f)
        turn(ship,"collar",BRASS,.178f to 0f,.18f to .202f,.205f to .212f,.252f to .215f,.253f to 0f)
        turn(ship,"hull",PORCELAIN,.225f to 0f,.226f to .198f,.354f to .254f,.62f to .313f,
            .85f to .326f,1.04f to .316f,1.18f to .291f,1.28f to .254f,1.28f to 0f)
        turn(ship,"stripe",rgb,.372f to .26f,.39f to .271f,.439f to .283f,.446f to .28f)
        turn(ship,"seam",BRASS,1.18f to .291f,1.19f to .295f,1.216f to .289f,1.219f to .28f)
        turn(ship,"nose",rgb,1.22f to 0f,1.22f to .283f,1.31f to .246f,1.404f to .2f,
            1.51f to .144f,1.61f to .086f,1.713f to .03f,1.74f to 0f)
        // Four swept stabilizers. Each section is a real convex prism.
        val fin=mesh("stabilizer"){
            prism(listOf(.361f to .016f,.491f to .016f,.483f to .261f,.288f to .645f,.205f to .322f),
                .093f,"Stabilizer")
        }
        repeat(4) {i->
            val side=ship.child()
            side.aroundY(i*PI.toFloat()/2f)
            side.child().form(fin,enamel(rgb))
            side.box(.425f,.022f,0f,.141f,.044f,.099f,INK,.015f)
        }
        oval(ship,0f,.865f,.304f,.407f,.407f,.115f,INK)
        oval(ship,0f,.865f,.339f,.362f,.362f,.104f,BRASS)
        oval(ship,0f,.865f,.373f,.289f,.289f,.095f,0x14548e)
        oval(ship,-.022f,.898f,.398f,.204f,.179f,.046f,0x2ac3ee)
        oval(ship,-.06f,.93f,.42f,.08f,.041f,.014f,PORCELAIN,false).aroundZ(.54f)
        repeat(8){i->
            val a=i*PI.toFloat()*.25f
            oval(ship,.167f*cos(a),.865f+.167f*sin(a),.361f,.02f,.02f,.025f,CREAM)
        }
        val engine=ship.child(0f,.085f,0f)
        flame=engine
        turn(engine,"plume",0xff753d,-.57f to 0f,-.34f to .124f,-.19f to .16f,-.042f to .131f,0f to .086f,lit=false)
        // The brighter inner core is visible below the nozzle from the front and the back.
        for(z in listOf(.071f,-.071f))
            oval(engine,0f,-.229f,z,.19f,.402f,.208f,0xffdf67,false)
        engine.enabled=false
    }

    fun mill(art:Shapes,parent:Entity,rgb:Int)=with(art) {
        val tower=parent.child()
        turn(tower,"grass",0x4cb798,0f to 0f,0f to .354f,.038f to .383f,.072f to .358f,.074f to 0f)
        turn(tower,"tower",CREAM,.07f to 0f,.07f to .259f,.114f to .264f,.74f to .174f,.8f to .159f,.81f to 0f)
        turn(tower,"skirt",TIMBER,.068f to .256f,.068f to .268f,.113f to .267f,.124f to .25f)
        turn(tower,"cap",rgb,.695f to 0f,.695f to .235f,.72f to .239f,.815f to .195f,.89f to .13f,.955f to .037f,.98f to 0f)
        oval(tower,0f,.968f,0f,.076f,.076f,.076f,BRASS)
        tower.box(0f,.201f,.238f,.153f,.254f,.045f,TIMBER,.016f)
        tower.box(0f,.192f,.264f,.108f,.227f,.025f,rgb,.008f)
        oval(tower,.035f,.184f,.282f,.018f,.018f,.018f,BRASS)
        for(i in 0..3) {
            val wall=tower.child()
            wall.aroundY(.78f+i*PI.toFloat()/2f)
            wall.box(0f,.447f,.207f,.102f,.151f,.039f,TIMBER,.01f)
            wall.box(0f,.449f,.232f,.076f,.119f,.018f,0xffc554,.005f,true)
            wall.box(0f,.449f,.245f,.088f,.013f,.012f,CREAM,.003f)
        }
        val blades=tower.child(0f,.76f,.315f)
        rotor=blades
        // A fixed axle and quatrefoil hub, clear of the animated blade plane.
        oval(tower,0f,.76f,.245f,.11f,.11f,.21f,TIMBER)
        val sail=mesh("sail"){
            prism(listOf(.021f to .131f,.096f to .164f,.139f to .44f,.021f to .46f),.023f,"Sail")
        }
        repeat(4){i->
            val spoke=blades.child()
            spoke.aroundZ(i*PI.toFloat()*.5f)
            spoke.box(0f,.251f,0f,.038f,.48f,.038f,TIMBER,.007f)
            spoke.child().form(sail,enamel(PORCELAIN))
            for(j in 0..2) {
                val width=.073f+.017f*j
                spoke.box(.019f+width*.5f,.195f+.105f*j,.015f,width,.015f,.013f,rgb,.003f)
            }
        }
        oval(blades,0f,0f,0f,.191f,.191f,.115f,rgb)
        oval(blades,0f,0f,.056f,.098f,.098f,.064f,BRASS)
        blades.aroundZ(.55f)
    }

    fun frame(ms:Long,running:Boolean,dragging:Boolean) {
        if(rotor==null && spinningPot==null && flame==null)return
        val dt=if(last<0)0f else (ms-last).coerceIn(0,66)*.001f
        last=ms
        val accel=if(running && !dragging) 1f else 0f
        if(accel==0f && intensity==0f)return
        intensity+=(accel-intensity)*(1f-exp(-dt*if(accel>0f) 6f else 10f))
        if(intensity<.003f && accel==0f)intensity=0f
        position=(position+dt*intensity)%(PI.toFloat()*40f)
        rotor?.aroundZ(.55f-3.1f*position)
        spinningPot?.aroundY(1.45f*position)
        flame?.let {
            val show=intensity>.015f
            if(it.selfEnabled!=show)it.enabled=show
            if(show){
                val t=(ms%10000)*.001f
                val length=intensity*(.86f+.1f*sin(47f*t)+.06f*sin(73f*t))
                it.tr.setScaleVector(Vector3(intensity,length,intensity))
            }
        }
    }
}
