package com.wultonhan.cursorxr

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

internal data class SurfaceLine(val a:Pt,val b:Pt,val offset:Pt,val mesh:Boolean)
internal data class RoomHit(val point: Pt, val normal: Pt, val label: String)

private fun Pt.valid() = x.isFinite() && y.isFinite() && z.isFinite()
private fun Pt.dotRoom(v:Pt) = x*v.x + y*v.y + z*v.z
private fun Pt.norm() = sqrt(dotRoom(this))
private fun Pt.timesRoom(v:Float) = Pt(x*v, y*v, z*v)
private fun Pt.offset(d:Pt,v:Float) = Pt(x+d.x*v,y+d.y*v,z+d.z*v)
private fun Pt.delta(v:Pt) = Pt(x-v.x,y-v.y,z-v.z)
private fun Pt.unitRoom(): Pt? {
    val n=norm()
    return if(n.isFinite() && n>1e-7f) timesRoom(1f/n) else null
}

internal fun surfaceLabel(label:String) = when(label) {
    "桌子","桌上","茶几","桌","餐桌","书桌" -> "桌面"
    "墙","墙上","墙壁" -> "墙面"
    "地板","地上","地" -> "地面"
    "天花","屋顶" -> "天花板"
    "窗" -> "窗户"
    else -> label
}

/** One immutable block in eye-height-adjusted Stage metres. Mesh semantics are per vertex.
 * Broad phase is the actual transformed AABB. Narrow phase uses only indexed triangles,
 * so anchors with holes or a non-rectangular footprint never extend to the whole box. */
internal class RoomPatch private constructor(
    private val v:FloatArray, private val ix:IntArray, val plane:String?,
    private val semantics:Array<String>?, val width:Float, val height:Float,
    private val lo:Pt, private val hi:Pt
) {
    val bytes = v.size*4 + ix.size*4 + (semantics?.size?:0)*8
    private val mid = Pt((lo.x+hi.x)*.5f,(lo.y+hi.y)*.5f,(lo.z+hi.z)*.5f)
    val representative: RoomHit? = if(plane==null) null else middle(plane)

    companion object {
        fun create(vertices:FloatArray, indices:IntArray, plane:String?=null, semantics:Array<String>?=null,
                   width:Float=0f, height:Float=0f): RoomPatch? {
            if(vertices.size !in 9..196608 || indices.size !in 3..393216 ||
                vertices.size%3!=0 || indices.size%3!=0 || indices.any{it !in 0 until vertices.size/3} ||
                !width.isFinite() || !height.isFinite() || width<0 || height<0) return null
            var x0=Float.POSITIVE_INFINITY; var y0=x0; var z0=x0
            var x1=-x0; var y1=x1; var z1=x1
            for(i in vertices.indices step 3) {
                val x=vertices[i]; val y=vertices[i+1]; val z=vertices[i+2]
                if(abs(x) !in 0f..200f || abs(y) !in 0f..200f || abs(z) !in 0f..200f)return null
                x0=min(x,x0); y0=min(y,y0); z0=min(z,z0)
                x1=max(x,x1); y1=max(y,y1); z1=max(z,z1)
            }
            return RoomPatch(vertices,indices,plane,semantics?.takeIf{it.size==vertices.size/3},
                width,height,Pt(x0,y0,z0),Pt(x1,y1,z1))
        }
    }

    private fun label(i:Int): String {
        if(plane!=null)return plane
        val tags=semantics ?: return "网格"
        val a=tags[ix[i]]; val b=tags[ix[i+1]]; val c=tags[ix[i+2]]
        if(a=="" || b=="" || c=="")return ""
        return when { a==b || a==c -> a; b==c -> b; else -> "网格" }
    }

    private fun vertex(i:Int) = Pt(v[ix[i]*3],v[ix[i]*3+1],v[ix[i]*3+2])
    private fun normal(i:Int):Pt? {
        val p=vertex(i); val a=vertex(i+1).delta(p); val b=vertex(i+2).delta(p)
        return Pt(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x).unitRoom()
    }

    // A center outside a concave surface would put an object in mid-air.
    private fun middle(tag:String):RoomHit? {
        var best:RoomHit?=null
        var distance=Float.POSITIVE_INFINITY
        for(i in ix.indices step 3) {
            if(label(i)!=tag) continue
            val n=normal(i) ?:continue
            if(best==null) {
                val center=trace(mid.offset(n,.25f),n.timesRoom(-1f),.5f)
                if(center?.label==tag)return center
            }
            val p=vertex(i).offset(vertex(i+1),1f).offset(vertex(i+2),1f).timesRoom(1f/3)
            val d=p.delta(mid).norm()
            if(d<distance){distance=d;best=RoomHit(p,n,tag)}
        }
        return best
    }

    fun named(tag:String, from:Pt):RoomHit? {
        val h=if(plane!=null) representative?.takeIf{it.label==tag}
            else if(semantics?.contains(tag)==true) middle(tag) else null
        if(h==null)return null
        return if(h.normal.dotRoom(from.delta(h.point))<0f)h.copy(normal=h.normal.timesRoom(-1f)) else h
    }

    private fun intersects(o:Pt,d:Pt,limit:Float):Boolean {
        var near=0f;var far=limit
        fun axis(x:Float,dx:Float,a:Float,b:Float):Boolean {
            if(abs(dx)<1e-7f)return x in a..b
            val l=(a-x)/dx; val r=(b-x)/dx
            near=max(near,min(l,r));far=min(far,max(l,r))
            return near<=far+.0001f
        }
        return axis(o.x,d.x,lo.x,hi.x) && axis(o.y,d.y,lo.y,hi.y) && axis(o.z,d.z,lo.z,hi.z)
    }

    // A bounded, on-demand view of the measured triangles. Shared plane edges
    // cancel so a desk shows its actual perimeter, including holes.
    fun outline(budget:Int):List<SurfaceLine> {
        if(budget<=0)return emptyList()
        val edges=linkedMapOf<Long,SurfaceLine>()
        val stride=if(plane!=null && ix.size<12000) 3 else 3*max(1,ix.size/budget)
        val perimeter=plane!=null && stride==3
        for(i in ix.indices step stride){
            if(label(i).isEmpty())continue
            val n=normal(i)?:continue
            for(k in 0..2){
                val u=i+k
                val v=i+(k+1)%3
                val key=(min(ix[u],ix[v]).toLong() shl 32) or max(ix[u],ix[v]).toLong()
                if(key in edges){if(perimeter)edges.remove(key);continue}
                val a=vertex(u);val b=vertex(v)
                val d=b.delta(a)
                if(d.norm()<.015f)continue
                val perp=Pt(n.y*d.z-n.z*d.y,n.z*d.x-n.x*d.z,n.x*d.y-n.y*d.x).unitRoom()?:continue
                edges[key]=SurfaceLine(a,b,perp.timesRoom(if(plane==null).0015f else .0035f),plane==null)
            }
        }
        return edges.values.take(budget)
    }

    /** Two-sided Möller–Trumbore. No per-triangle allocations in the per-frame ray test. */
    fun trace(o:Pt,d:Pt,limit:Float):RoomHit? {
        if(!intersects(o,d,limit))return null
        var t=limit
        var index=-1
        for(i in ix.indices step 3) {
            val a=3*ix[i]; val b=3*ix[i+1]; val c=3*ix[i+2]
            val ux=v[b]-v[a];val uy=v[b+1]-v[a+1];val uz=v[b+2]-v[a+2]
            val vx=v[c]-v[a];val vy=v[c+1]-v[a+1];val vz=v[c+2]-v[a+2]
            val px=d.y*vz-d.z*vy;val py=d.z*vx-d.x*vz;val pz=d.x*vy-d.y*vx
            val det=ux*px+uy*py+uz*pz
            if(abs(det)<1e-7f)continue
            val sx=o.x-v[a];val sy=o.y-v[a+1];val sz=o.z-v[a+2]
            val u=(sx*px+sy*py+sz*pz)/det
            if(u<0 || u>1)continue
            val qx=sy*uz-sz*uy;val qy=sz*ux-sx*uz;val qz=sx*uy-sy*ux
            val w=(d.x*qx+d.y*qy+d.z*qz)/det
            if(w<0 || u+w>1.00001f)continue
            val dist=(vx*qx+vy*qy+vz*qz)/det
            if(dist>=.04f && dist<t && label(i).isNotEmpty()){index=i;t=dist}
        }
        if(index<0)return null
        val n=normal(index) ?:return null
        return RoomHit(o.offset(d,t),if(n.dotRoom(d)>0) n.timesRoom(-1f) else n,label(index))
    }
}

/** No UUID, human geometry or raw mesh is included in the optional model summary. */
internal class RoomSense {
    private val planes=linkedMapOf<UUID,RoomPatch>()
    private val meshes=linkedMapOf<UUID,RoomPatch>()
    @Volatile private var surfaces=emptyList<RoomPatch>()
    @Volatile private var state="未开启"
    @Synchronized internal fun clear(message:String="已暂停"){
        planes.clear(); meshes.clear(); surfaces=emptyList(); state=message
    }
    @Synchronized internal fun update(id:UUID, isPlane:Boolean, patch:RoomPatch?) {
        val map=if(isPlane) planes else meshes
        map.remove(id)
        if(patch!=null) map[id]=patch
        var size=map.values.sumOf{it.bytes}
        while(map.size>(if(isPlane)128 else 256) || size>(if(isPlane)2 else 12)*1024*1024) {
            size-=map.remove(map.keys.first())!!.bytes
        }
        surfaces=planes.values+meshes.values
    }
    fun status():String {
        val list=surfaces
        if(list.isEmpty())return state
        val n=list.count{it.plane!=null}
        return "平面 $n · 网格 ${list.size-n}"
    }

    fun hit(origin:Pt,direction:Pt):RoomHit? {
        val d=direction.unitRoom()?:return null
        if(!origin.valid())return null
        var distance=10f
        var planeHit=false
        var result:RoomHit?=null
        for(p in surfaces) {
            // Prefer a matching stable plane over a nearly coincident noisy mesh.
            val limit=if(p.plane==null && planeHit) distance-.018f else distance
            val h=p.trace(origin,d,limit) ?:continue
            distance=h.point.delta(origin).norm()
            planeHit=p.plane!=null && p.plane!="平面"
            result=h
        }
        return result
    }

    fun nearest(label:String,from:Pt):RoomHit? {
        if(!from.valid())return null
        val tag=surfaceLabel(label)
        if(tag.isBlank())return null
        val list=surfaces
        for(usePlane in listOf(true,false)) {
            val h=list.asSequence().filter{(it.plane!=null)==usePlane}
                .mapNotNull{it.named(tag,from)}
                .filter{it.point.delta(from).norm()<=10f}
                .minByOrNull{it.point.delta(from).norm()}
            if(h!=null)return h
        }
        return null
    }

    fun outline(from:Pt):List<SurfaceLine> {
        val list=surfaces
        val focus=list.filter{it.plane!=null}.sortedBy{it.representative?.point?.delta(from)?.norm()?:100f}
        val lines=mutableListOf<SurfaceLine>()
        for(p in focus){
            if(lines.size>=768)break
            lines.addAll(p.outline(min(128,768-lines.size)))
        }
        val blocks=list.filter{it.plane==null}
        val perBlock=(1152/blocks.size.coerceAtLeast(1)).coerceIn(3,192)
        for(m in blocks)lines.addAll(m.outline(perBlock))
        return lines
    }

    fun summary():JSONArray {
        val out=JSONArray()
        fun roundCm(n:Float) = (n*100).roundToInt()/100.0
        fun vector(v:Pt) = JSONArray(listOf(roundCm(v.x),roundCm(v.y),roundCm(v.z)))
        val data=surfaces.filter{it.representative!=null && it.plane!="平面"}
            .sortedByDescending{it.width*it.height}
        for(s in (data.distinctBy{it.plane}+data).distinct().take(8)){
            val h=s.representative!!
            out.put(JSONObject().put("label",h.label).put("p",vector(h.point))
                .put("normal",vector(h.normal)).put("size",JSONArray(listOf(roundCm(s.width),roundCm(s.height)))))
        }
        return out
    }
}
