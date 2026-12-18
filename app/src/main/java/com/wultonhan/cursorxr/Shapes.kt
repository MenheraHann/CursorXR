package com.wultonhan.cursorxr

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import kotlin.math.*

internal val Entity.tr:TransformComponent
    get()=components[TransformComponent::class.java] ?: TransformComponent().also{components.set(it)}
internal fun Entity.child(x:Float=0f,y:Float=0f,z:Float=0f)=Entity().also{
    addChild(it)
    it.tr.setPosition(Vector3(x,y,z))
}
internal fun Entity.scale(f:Float) = tr.setScaleVector(Vector3(f,f,f))
internal fun Entity.face(){
    components.set(LookAtComponent())
    val look=checkNotNull(components[LookAtComponent::class.java])
    look.alignLocalUpToWorldUp=false
    look.lookAtForwardDirection=LookAtForwardDirection.POSITIVE_Z
    look.setViewerAsTarget()
}
private class Faces {
    private val points=ArrayList<Vector3>()
    private val normals=ArrayList<Vector3>()
    private val indices=ArrayList<Int>()
    fun face(a:Vector3,b:Vector3,c:Vector3,d:Vector3?=null) {
        val u=b.x-a.x;val v=b.y-a.y;val w=b.z-a.z
        val i=c.x-a.x;val j=c.y-a.y;val k=c.z-a.z
        val x=v*k-w*j;val y=w*i-u*k;val z=u*j-v*i
        val len=sqrt(x*x+y*y+z*z)
        val normal=Vector3(x/len,y/len,z/len)
        val n=points.size
        points.add(a);points.add(b);points.add(c)
        repeat(3){normals.add(normal);indices.add(n+it)}
        if(d!=null){
            points.add(d);normals.add(normal)
            indices.add(n);indices.add(n+2);indices.add(n+3)
        }
    }
    fun mesh(name:String)=MeshResource.createWithMeshModel(MeshModel(points,indices,normals=normals),name=name)
}

// Extrude a convex, counterclockwise outline.
internal fun prism(outline:List<Pair<Float,Float>>,depth:Float,name:String):MeshResource{
    val faces=Faces()
    val front=outline.map{Vector3(it.first,it.second,depth*.5f)}
    val back=front.map{Vector3(it.x,it.y,-it.z)}
    fun fill(a:Int,b:Int,c:Int) {
        faces.face(front[a],front[b],front[c])
        faces.face(back[a],back[c],back[b])
    }
    for(i in 1 until outline.lastIndex)fill(0,i,i+1)
    for(i in outline.indices){
        val j=(i+1)%outline.size
        faces.face(front[i],back[i],back[j],front[j])
    }
    return faces.mesh(name)
}

internal fun linear(v:Int)=(v/255f).pow(2.15f)
internal fun color(hex:Int,mul:Float=1f,alpha:Float=1f)=Color4(
    linear((hex shr 16) and 255)*mul,linear((hex shr 8) and 255)*mul,linear(hex and 255)*mul,alpha)

internal class Shapes {
    val glass=CursorGlass()
    private val finishes=mutableMapOf<Boolean,TextureResource>()
    private val meshes=mutableMapOf<String,MeshResource>()
    private val materials=mutableMapOf<String,Material>()
    private val shapes=mutableMapOf<String,ShapeResource>()
    // Last-entity removal must not invalidate cache entries used by undo and recoloring.
    // The stage owns these shared resources and explicitly releases them in close().
    private val phys=PhysicsMaterialResource().apply { toGlobal() }
    fun mesh(key:String,build:()->MeshResource)=meshes.getOrPut(key){ build().apply { toGlobal() } }
    fun enamel(rgb:Int)=materials.getOrPut("p"+rgb){
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply{
            toGlobal()
            setBaseColor(color(rgb))
            setRoughness(.32f)
            setMetallic(.025f)
            setEmissiveColor(color(rgb,.31f))
        }
    }
    // Two small tintable albedos for the entire studio. Their broad wash and fine flecks
    // follow the turned surface. Actual specular highlights come from the PBR material.
    fun porcelain(rgb:Int,ribbed:Boolean=true)=materials.getOrPut((if(ribbed)"glaze" else "satin")+rgb) {
        val finish=finishes.getOrPut(ribbed) {
            val side=192
            val data=IntArray(side*side)
            val rng=kotlin.random.Random(318)
            for(i in data.indices){
                val u=((i%side+.5f)/side-.5f)*2f
                val v=(i/side+.5f)/side
                val x=abs(u)
                val wash=.98f-.26f*x*x-.16f*(1f-v).pow(3f)+.046f*cos(v*19+u*3)
                val slip=if(ribbed).045f*cos(12f*acos(u))+.02f*sin(7f*u+v*11f)
                    else -.05f*x*x+.105f*exp(-((u+.43f)*5f).pow(2))
                val grain=if(ribbed)rng.nextFloat()*.033f-.016f-if(rng.nextInt(160)==0).18f else 0f
                    else rng.nextFloat()*.018f-.009f
                val a=((wash+slip+grain)*251f).roundToInt().coerceIn(0,255)
                data[i]=(0xff shl 24) or (a shl 16) or (a shl 8) or min(a+7,255)
            }
            val image=android.graphics.Bitmap.createBitmap(data,side,side,android.graphics.Bitmap.Config.ARGB_8888)
            TextureResource.create(image).apply {toGlobal()}
        }
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply{
            toGlobal()
            setBaseColor(color(rgb,1.14f))
            setBaseColorTexture(finish)
            setRoughness(if(ribbed).215f else .32f)
            setMetallic(.065f)
            setEmissiveColor(color(rgb,.27f))
            setEmissiveTexture(finish)
        }
    }
    fun flat(rgb:Int,alpha:Float=1f)=materials.getOrPut("f"+rgb+"-"+alpha){
        UnlitMaterial.create(if(alpha==1f)BlendingMode.OPAQUE else BlendingMode.TRANSPARENT).apply{
            toGlobal()
            setBaseColor(color(rgb,1f,alpha))
            setCullingMode(MaterialCullingMode.NONE)
            if(alpha<1f)setDepthWrite(false)
        }
    }
    fun Entity.form(m:MeshResource,mat:Material):Entity{
        components.set(ModelComponent(m,mat))
        return this
    }
    fun Entity.box(x:Float,y:Float,z:Float,w:Float,h:Float,d:Float,rgb:Int,r:Float=.01f,unlit:Boolean=false):Entity{
        val m=mesh("b-$w-$h-$d-$r"){MeshResource.createBox(Vector3(w,h,d),r)}
        return child(x,y,z).form(m,if(unlit)flat(rgb) else enamel(rgb))
    }
    private fun roof()=mesh("tri"){ prism(listOf(-.5f to 0f,.5f to 0f,0f to .65f),.90f,"Roof") }
    private fun sphere()=mesh("orb"){MeshResource.createSphere(.5f)}
    fun dot(parent:Entity,rgb:Int,s:Float)=parent.child().form(sphere(),flat(rgb)).apply{ scale(s) }
    fun ring(parent:Entity,rgb:Int)=parent.child().form(mesh("ring"){MeshResource.createTorus(.5f,.489f)},flat(rgb,.74f))
    private fun hit(e:Entity,key:String,box:Vector3?,highlight:Boolean=true) {
        val shape=shapes.getOrPut(key) {
            (if(box==null)ShapeResource.createSphere(.505f) else ShapeResource.createBox(box)).apply { toGlobal() }
        }
        e.components.set(CollisionComponent(collisionShape=listOf(shape),physicsMaterial=phys))
        e.components.set(InteractableComponent())
        if(highlight)e.components.set(HoverEffectComponent())
    }
    fun illuminate(group:Entity) {
        group.child(-.38f,.47f,-.72f).components.set(PointLightComponent(Color4.WHITE,38f,1.45f))
    }
    fun scan(parent:Entity,lines:List<SurfaceLine>):Entity {
        val group=parent.child()
        fun Pt.shift(v:Pt,k:Float)=Vector3(x+v.x*k,y+v.y*k,z+v.z*k)
        for((isMesh,edges) in lines.groupBy{it.mesh}){
            val faces=Faces()
            for(e in edges){
                faces.face(e.a.shift(e.offset,1f),e.b.shift(e.offset,1f),
                    e.b.shift(e.offset,-1f),e.a.shift(e.offset,-1f))
            }
            // The model owns these transient resources. Do not retain a room mesh in the global cache.
            group.child().form(faces.mesh("Scan-"+java.lang.System.nanoTime()),
                if(isMesh)flat(0x80baff,.40f) else flat(0x29f7bd,.90f))
        }
        return group
    }
    fun sensor(head:Entity):Entity = head.child().also {
        hit(it,"wake",Vector3(.14f,.14f,.08f),false)
    }
    private fun cursorTint(key:String, transparent:Boolean=false):UnlitMaterial {
        val mat = UnlitMaterial.create(if(transparent) BlendingMode.TRANSPARENT else BlendingMode.OPAQUE)
        mat.toGlobal()
        mat.setBaseColor(Color4.WHITE)
        mat.setCullingMode(MaterialCullingMode.NONE)
        if(transparent) mat.setDepthWrite(false)
        materials[key]=mat
        return mat
    }
    fun arrow(group:Entity):CursorArt {
        val root=group.child()
        val center=root.child()
        val tint=glass.create(group) ?: cursorTint("lens",true).apply { setCullingMode(MaterialCullingMode.BACK) }
        center.child().form(mesh("ink"){dartMesh(true)},tint).scale(DART_WIDTH)
        val edge=mesh("edge"){dartEdge()}
        val rim=cursorTint("silver",true)
        center.child().form(edge,rim).scale(DART_WIDTH)
        val streak=EdgeSweep()
        val glint=try {
            val strip=mesh("glint"){streak.create()}
            center.child().form(strip,flat(0xffffff)).apply {
                scale(DART_WIDTH)
                enabled=false
            }
        } catch (e:Exception) {
            android.util.Log.w("CursorXR","Dynamic edge unsupported, using a pulsing bevel",e)
            null
        }
        val fade=cursorTint("pulse",true)
        val wave=center.child(0f,0f,-.003f).form(mesh("ripple"){dartEdge(true)},fade).apply { enabled=false }
        return CursorArt(root,center,tint,rim,streak,glint,wave,fade)
    }
    fun build(item:Item,obj:Entity,desk:Desk,rig:Rig,onHit:(Entity)->Unit):Film? {
        val h=height(item)/item.size
        val face=obj.child(0f,h/2f,0f)
        val rgb=item.color
        var movie: Film?=null
        when(item.kind){
            Kind.VASE->rig.pottery(this,obj,item)
            Kind.ROCKET->rig.rocket(this,obj,rgb)
            Kind.WINDMILL->rig.mill(this,obj,rgb)
            Kind.CURSOR->{
                val dart=mesh("dart"){dartMesh(false)}
                obj.child(DART_CENTER-.5f,1f-DART_CENTER,0f).form(dart,enamel(rgb))
            }
            Kind.BOX->face.form(mesh("box"){MeshResource.createBox(Vector3(1f,1f,1f),.064f)},enamel(rgb))
            Kind.BALL->face.form(sphere(),enamel(rgb))
            Kind.CYLINDER->face.form(mesh("cylinder"){MeshResource.createCylinder(1f,.5f)},enamel(rgb))
            Kind.TRIANGLE->obj.child().form(roof(),enamel(rgb))
            Kind.HOUSE->{
                val rim=0xffefd3
                val glass=0x243852
                obj.box(0f,.404f,0f,.892f,.808f,.793f,rgb,.035f)
                obj.box(0f,.035f,0f,.938f,.07f,.839f,0xffc799)
                obj.child(0f,.8f,0f).form(roof(),enamel(0x4166ec))
                obj.box(.27f,1.169f,-.12f,.132f,.32f,.134f,rgb)
                obj.box(.27f,1.334f,-.12f,.17f,.052f,.165f,rim)
                obj.box(-.198f,.278f,.404f,.29f,.54f,.065f,rim,.027f)
                obj.box(-.198f,.26f,.427f,.239f,.491f,.069f,0xffb534,.018f)
                obj.child(-.119f,.251f,.466f).form(sphere(),enamel(0x653c20)).scale(.043f)
                obj.box(-.198f,.029f,.482f,.345f,.06f,.162f,rim,.014f)
                for(side in listOf(0f,1f,-1f)){
                    val wall=obj.child()
                    wall.tr.setEulerAngles(EulerAngles(0f,90f*side,0f))
                    val x=if(side==0f).17f else 0f
                    val z=if(side==0f).402f else .45f
                    wall.box(x,.445f,z,.302f,.314f,.04f,rim)
                    wall.box(x,.445f,z+.021f,.253f,.265f,.022f,glass)
                    wall.box(x,.445f,z+.034f,.014f,.272f,.014f,rim,.004f)
                    wall.box(x,.445f,z+.034f,.253f,.014f,.014f,rim,.004f)
                    wall.box(x,.284f,z+.02f,.34f,.032f,.067f,rim)
                }
                obj.child(0f,1.012f,.45f).form(sphere(),enamel(rim)).tr.setScaleVector(Vector3(.18f,.18f,.034f))
                obj.child(0f,1.012f,.46f).form(sphere(),enamel(glass)).tr.setScaleVector(Vector3(.139f,.139f,.04f))
            }
            Kind.VIDEO->{
                obj.box(0f,h*.5f,-.02f,1.032f,h+.032f,.034f,0x162223,.016f)
                movie=Film(desk,face,item.id,item.clip).also { it.open() }
            }
        }
        hit(face,item.kind.name,when(item.kind){
            Kind.BALL->null
            Kind.VIDEO->Vector3(1f,h,.035f)
            Kind.CURSOR->Vector3(1f,h,.16f)
            Kind.ROCKET->Vector3(1f,h,.77f)
            Kind.WINDMILL->Vector3(1f,h,.85f)
            Kind.VASE->Vector3(1f,h,1f)
            else->Vector3(1f,h,if(item.kind==Kind.BOX)1f else .9f)
        })
        onHit(face)
        return movie
    }
    fun close() {
        glass.close()
        materials.values.forEach{ runCatching{ it.close() } }
        finishes.values.forEach{runCatching{it.close()}}
        meshes.values.forEach{runCatching{it.close()}}
        shapes.values.forEach{runCatching{it.close()}}
        runCatching{phys.close()}
    }
}
