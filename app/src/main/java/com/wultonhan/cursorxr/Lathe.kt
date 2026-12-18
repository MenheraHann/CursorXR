package com.wultonhan.cursorxr

import kotlin.math.*

/** Diameters as a percentage of the object's bounding width, from foot to rim.
 * Store values by value so an in-progress stroke cannot mutate past undo frames. */
data class Profile(val foot:Int, val base:Int, val belly:Int, val shoulder:Int, val neck:Int, val lip:Int) {
    init { require(values().all { it in MIN..MAX }) }
    fun values() = listOf(foot,base,belly,shoulder,neck,lip)
    fun edit(i:Int, value:Int):Profile {
        val d=values().toMutableList()
        d[i]=value.coerceIn(MIN,MAX)
        return from(d)
    }
    companion object {
        const val MIN=18
        const val MAX=100
        val CLASSIC=Profile(46,78,94,76,36,46)
        val FLASK=Profile(50,89,94,60,24,26)
        val TRUMPET=Profile(54,61,56,38,58,95)
        val JAR=Profile(70,93,95,93,80,78)
        fun from(d:List<Int>):Profile {
            require(d.size==6)
            return Profile(d[0],d[1],d[2],d[3],d[4],d[5])
        }
    }
}

/** Shape-preserving cubic Hermite interpolation. Horizontal tangent at extrema,
 * harmonic mean elsewhere. This keeps arbitrarily edited rings inside their envelope. */
internal class Meridian(profile:Profile) {
    private val d=profile.values()
    fun diameter(h:Float):Float {
        val u=h.coerceIn(0f,1f)*5
        val i=u.toInt().coerceIn(0,4)
        val t=u-i
        fun slope(j:Int):Float {
            if(j<=0 || j>=5)return 0f
            val a=d[j]-d[j-1]
            val b=d[j+1]-d[j]
            return if(a*b<=0)0f else 2f*a*b/(a+b)
        }
        return (d[i]+(d[i+1]-d[i])*t*t*(3-2*t)+
            t*(1-t)*((1-t)*slope(i)-t*slope(i+1))).coerceIn(18f,100f)
    }
    fun radius(h:Float)=diameter(h)*.005f
}

/** A lathe cross-section is walked up the outer wall and back down the inner wall.
 * Radius zero terminates each cap in a triangle fan, never a ring of degenerate quads. */
internal data class Section(val y:Float,val r:Float)
internal data class Solid(val vertices:List<Pt>,val normals:List<Pt>,val triangles:List<Int>)

internal fun lathe(points:List<Section>, sides:Int=40, reeds:Int=0):Solid {
    require(points.size in 2..144 && sides in 8..96 && reeds in 0..16)
    require(points.all {it.r.isFinite() && it.r>=0f && it.y.isFinite()})
    require(points.any {it.r>0f} && points.zipWithNext().all{(a,b)->a!=b})
    val v=ArrayList<Pt>(points.size*sides)
    val n=ArrayList<Pt>(points.size*sides)
    val faces=ArrayList<Int>((points.size-1)*sides*6)
    val starts=IntArray(points.size)
    for((j,p) in points.withIndex()) {
        starts[j]=v.size
        val lo=points[max(0,j-1)]
        val hi=points[min(points.lastIndex,j+1)]
        val dr=hi.r-lo.r
        val dy=hi.y-lo.y
        require(hypot(dr,dy)>.000001f)
        if(p.r==0f) {
            require(j==0 || j==points.lastIndex)
            v.add(Pt(0f,p.y,0f)); n.add(Pt(0f,if(dr>0f)-1f else 1f,0f))
            continue
        }
        for(i in 0 until sides) {
            val a=i*(2*PI/sides).toFloat()
            val c=cos(a);val s=sin(a)
            val rib=if(reeds>0) .019f else 0f
            val k=1f-rib*(1f-cos(reeds*a))
            val dk=-rib*reeds*sin(reeds*a)
            v.add(Pt(c*p.r*k,p.y,s*p.r*k))
            val x=dy*(c+s*dk/k); val z=dy*(s-c*dk/k); val y=-dr*k
            val l=sqrt(x*x+y*y+z*z)
            n.add(Pt(x/l,y/l,z/l))
        }
    }
    for(j in 1..points.lastIndex) {
        val a=starts[j-1];val b=starts[j]
        for(i in 0 until sides){
            val k=(i+1)%sides
            if(points[j-1].r>0f) {
                faces.add(a+i);faces.add(if(points[j].r>0f)b+i else b);faces.add(a+k)
            }
            if(points[j].r>0f) {
                faces.add(if(points[j-1].r>0f)a+k else a);faces.add(b+i);faces.add(b+k)
            }
        }
    }
    return Solid(v,n,faces)
}

internal const val VASE_HEIGHT=1.14f
internal fun vessel(profile:Profile):Solid {
    val curve=Meridian(profile)
    val foot=curve.radius(0f);val lip=curve.radius(1f)
    val edge=buildList {
        add(Section(0f,0f))
        add(Section(0f,foot-.014f))
        for(i in 0..35) add(Section(.014f+i*(VASE_HEIGHT-.026f)/35,curve.radius(i/35f)))
        // Rolled lip and actual inner surface. Both are visible from above.
        add(Section(VASE_HEIGHT,lip-.011f))
        add(Section(VASE_HEIGHT-.012f,lip-.024f))
        for(i in 34 downTo 1)add(Section(.014f+i*(VASE_HEIGHT-.026f)/35,curve.radius(i/35f)-.024f))
        add(Section(.038f,foot-.034f))
        add(Section(.038f,0f))
    }
    return lathe(edge,64,12)
}

/** Map a touch to the nearest height, interpolating all rows crossed by a fast stroke.
 * The graph uses the right half of an axisymmetric object. */
internal data class ProfilePoint(val row:Int,val diameter:Int)
internal fun profileStroke(profile:Profile, start:ProfilePoint?, end:ProfilePoint):Profile {
    require(end.row in 0..5 && (start==null || start.row in 0..5))
    var edited=profile
    if(start!=null && start.row!=end.row) {
        val step=if(start.row<end.row) 1 else -1
        var i=start.row+step
        while(i!=end.row) {
            val ratio=(i-start.row).toFloat()/(end.row-start.row)
            edited=edited.edit(i,(start.diameter+(end.diameter-start.diameter)*ratio).roundToInt())
            i+=step
        }
    }
    return edited.edit(end.row,end.diameter)
}
