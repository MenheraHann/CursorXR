package com.wultonhan.cursorxr

import kotlin.math.*

internal data class Aim(
    val point:Pt, val hit:Int?=null, val wall:RoomHit?=null, val pageKey:Int?=null,
    val input:String="default", val viewer:Pt=Pt(0f,0f,0f),
    val view:ViewAxes?=null
) {
    val target get()=when {
        hit!=null->"物体"
        pageKey!=null->"网页"
        else->wall?.label?:"空中"
    }

    // Positive Z is the front of a screen. Keep screens upright even on a sloped surface.
    val yaw:Float get(){
        val n=wall?.normal
        return if(n!=null && abs(n.y)<.45f)atan2(n.x,n.z)
        else atan2(viewer.x-point.x,viewer.z-point.z)
    }
    fun place(width:Float, height:Float, screen:Boolean=false, center:Boolean=false):Pt {
        val n=wall?.normal
        val base=if(center)0f else -height*.5f
        if(n==null)return if(screen)point.copy(y=point.y+base) else point
        val offset=if(screen).025f else width*.5f+.008f
        return when {
            n.y>.65f -> point.copy(y=point.y+.006f+if(center)height*.5f else 0f)
            n.y<-.65f -> point.copy(y=point.y-.006f-if(center)height*.5f else height)
            else -> Pt(point.x+n.x*offset,point.y+base,point.z+n.z*offset)
        }
    }
}

/** Freeze horizontal axes at the beginning of speech. Keep gravity vertical.
 * The model sees a viewer-relative snapshot, never a second tracking stream. */
internal class ViewAxes private constructor(val origin:Pt,val yaw:Float) {
    private val c=cos(yaw)
    private val s=sin(yaw)
    fun local(p:Pt):Pt {
        val x=p.x-origin.x
        val z=p.z-origin.z
        return Pt(c*x-s*z,p.y-origin.y,s*x+c*z)
    }
    fun offset(p:Pt,right:Float,toward:Float)=
        Pt(p.x+c*right+s*toward,p.y,p.z-s*right+c*toward)
    companion object {
        fun capture(look:LookPose?):ViewAxes? {
            val d=look?.direction ?: return null
            if (!d.x.isFinite() || !d.z.isFinite() || d.x*d.x+d.z*d.z<.01f) return null
            return ViewAxes(look.origin,atan2(-d.x,-d.z))
        }
    }
}

/** Resolve actual surfaces, windows and models in one coordinate system, in any direction. */
internal fun resolveAim(o:Pt,ray:Pt,objects:List<Item>,pages:List<Page> = emptyList(),
                        room:RoomSense?=null,viewer:Pt=Pt(0f,0f,0f),input:String="default"):Aim? {
    if (!listOf(o.x,o.y,o.z,ray.x,ray.y,ray.z,viewer.x,viewer.y,viewer.z).all(Float::isFinite))return null
    val length=sqrt(ray.x*ray.x+ray.y*ray.y+ray.z*ray.z)
    if(length !in .0001f..10f)return null
    val d=Pt(ray.x/length,ray.y/length,ray.z/length)
    var near = Float.POSITIVE_INFINITY
    var target: Item? = null
    for (item in objects) {
        val h = height(item)
        val p = item.pos
        val c = cos(item.yaw)
        val s = sin(item.yaw)
        val dx = o.x-p.x
        val dz = o.z-p.z
        var lo = 0f
        var hi = 10f
        fun slab(v: Float, dir: Float, extent: Float): Boolean {
            if (abs(dir) < .0001f) return abs(v) <= extent
            val a = (-extent-v)/dir
            val b = (extent-v)/dir
            lo = max(lo,min(a,b))
            hi = min(hi,max(a,b))
            return hi >= lo
        }
        val depth = if (item.kind==Kind.VIDEO || item.kind==Kind.CURSOR) .035f else item.size*.5f
        if (slab(dx*c-dz*s,d.x*c-d.z*s,item.size*.5f+.013f) &&
            slab(o.y-p.y-h*.5f,d.y,h*.5f+.013f) &&
            slab(dx*s+dz*c,d.x*s+d.z*c,depth+.013f) && lo<near) {
            near=lo
            target=item
        }
    }
    var web:Page?=null
    for(page in pages) {
        val c=cos(page.yaw)
        val s=sin(page.yaw)
        val denom=s*d.x+c*d.z
        if(abs(denom)<.0001f)continue
        val dx=page.position.x-o.x
        val dz=page.position.z-o.z
        val t=(s*dx+c*dz)/denom
        if(t<.04f || t>=near)continue
        val u=c*(t*d.x-dx)-s*(t*d.z-dz)
        if(abs(u)>page.width*.5f || abs(o.y+t*d.y-page.position.y)>page.width*560/1920)continue
        near=t
        web=page
    }
    val real=room?.hit(o,d)
    if(real!=null){
        val p=real.point
        val distance=(p.x-o.x)*d.x+(p.y-o.y)*d.y+(p.z-o.z)*d.z
        if(distance+.015f<near)return Aim(p,wall=real,input=input,viewer=viewer)
    }
    if(web!=null)return Aim(web.position,pageKey=web.key,input=input,viewer=viewer)
    if(target!=null)return Aim(target.pos,target.id,input=input,viewer=viewer)
    run {
        // Project into free space at a comfortable distance from the current viewer.
        val advance=((o.x-viewer.x)*d.x+(o.y-viewer.y)*d.y+(o.z-viewer.z)*d.z)
        val t=(1.25f-advance).coerceIn(.25f,2f)
        return Aim(Pt(o.x+t*d.x,o.y+t*d.y,o.z+t*d.z),input=input,viewer=viewer)
    }
}

/** Tie pointing to the demonstrative in an evolving transcript, not the endpoint. */
internal class References {
    private var recent:Aim?=null
    private var seenAt=0L
    private val marks=mutableListOf<Aim>()
    private var first:Aim?=null
    private var consumed=0
    private val words=Regex("这里|那里|这儿|那儿|这个|那个|(?<=[在到放])这(?!些)|(?<=[在到放])那(?!些)")
    fun sample(aim:Aim, ms:Long) { recent=aim;seenAt=ms }
    fun live(ms:Long)=recent?.takeIf { ms-seenAt in 0L..1300L }
    fun begin() { first=null;marks.clear();consumed=0 }
    fun clear() { begin();recent=null }
    fun observe(text:String, fallback:Aim, ms:Long) {
        if(text.isEmpty()) return
        val here=live(ms)
        if(first==null) first=here ?: fallback
        val count=words.findAll(text).count()
        while(marks.size<count) marks.add(here ?: fallback)
    }
    fun take(clause:String,fallback:Aim,ms:Long):Aim {
        val result=preview(clause,fallback,ms)
        consumed+=words.findAll(clause).count()
        return result
    }
    /** A preview follows the same frozen referent as execution without consuming it. */
    fun preview(clause:String,fallback:Aim,ms:Long):Aim {
        val count=words.findAll(clause).count()
        val value=if(count>0) marks.getOrNull(consumed+count-1) else null
        return value ?: first ?: live(ms) ?: fallback
    }
}

