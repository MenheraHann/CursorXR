package com.wultonhan.cursorxr

import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4
import kotlin.math.*

/** Mesh origin is at the centre of the airframe. DART_OFFSET is its nose offset in metres. */
internal const val DART_WIDTH = .092f
internal const val DART_CENTER = .41f
internal const val DART_OFFSET = DART_WIDTH * DART_CENTER

// CCW in the x-right, y-up stage. Short wings curve into a shallow hollow at their join.
internal fun dartOutline() = buildList {
    var x = .215f
    var y = .048f
    fun quad(cx:Float, cy:Float, endX:Float, endY:Float, steps:Int = 10) {
        for (i in 0 until steps) {
            val t = i.toFloat() / steps
            val s = 1 - t
            add((s*s*x + 2*t*s*cx + t*t*endX) to -(s*s*y + 2*t*s*cy + t*t*endY))
        }
        x = endX
        y = endY
    }
    quad(-.079f,-.079f,.048f,.215f,16)
    quad(.17f,.554f,.274f,.89f)
    quad(.351f,1.116f,.466f,.899f)
    quad(.512f,.774f,.566f,.662f,6)
    quad(.595f,.595f,.662f,.566f)
    quad(.774f,.512f,.899f,.466f,6)
    quad(1.116f,.351f,.89f,.274f)
    quad(.554f,.17f,.215f,.048f)
}

/** The lens has a closed, smooth section. UV.x is radial distance, independent of winding. */
private class Relief {
    val vertices = ArrayList<Vector3>()
    private val colors = ArrayList<Color4>()
    private val indices = ArrayList<Int>()
    private val coords = ArrayList<Vector2>()
    fun vertex(x:Float, y:Float, z:Float, rgb:Int, radius:Float=0f) {
        coords.add(Vector2(radius,0f))
        vertices.add(Vector3(x,y,z))
        colors.add(color(rgb))
    }
    fun join(n:Int) {
        val a = vertices.size - 2*n
        for(i in 0 until n) {
            val j = (i+1)%n
            indices.add(a+i); indices.add(a+n+i); indices.add(a+n+j)
            indices.add(a+i); indices.add(a+n+j); indices.add(a+j)
        }
    }
    fun cap(n:Int, z:Float, rgb:Int, back:Boolean = false) {
        val start = if (back) vertices.size-n else 0
        val center = vertices.size
        vertex(0f,0f,z,rgb)
        for(i in 0 until n) {
            val j = (i+1)%n
            indices.add(center)
            indices.add(start+if(back) j else i)
            indices.add(start+if(back) i else j)
        }
    }
    fun mesh(name:String):MeshResource {
        // Smooth normals shared around the seam. Tangents are required by the spatial shader.
        val sum=Array(vertices.size){FloatArray(3)}
        for (t in indices.indices step 3) {
            val a=vertices[indices[t]]
            val b=vertices[indices[t+1]]
            val c=vertices[indices[t+2]]
            val x=(b.y-a.y)*(c.z-a.z)-(b.z-a.z)*(c.y-a.y)
            val y=(b.z-a.z)*(c.x-a.x)-(b.x-a.x)*(c.z-a.z)
            val z=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
            val length=sqrt(x*x+y*y+z*z).coerceAtLeast(1e-10f)
            for(j in t..t+2) {
                val n=sum[indices[j]]
                n[0]+=x/length; n[1]+=y/length; n[2]+=z/length
            }
        }
        val normals=sum.map { (x,y,z) ->
            val inv=1f/sqrt(x*x+y*y+z*z).coerceAtLeast(1e-8f)
            Vector3(x*inv,y*inv,z*inv)
        }
        val tangents=normals.map { n ->
            if(abs(n.y)<.9f) {
                val len=hypot(n.x,n.z)
                Vector4(n.z/len,0f,-n.x/len,1f)
            } else {
                val len=hypot(n.y,n.z)
                Vector4(0f,n.z/len,-n.y/len,1f)
            }
        }
        return MeshResource.createWithMeshModel(
            MeshModel(vertices,indices,normals=normals,tangents=tangents,uv0=coords,colors=colors),name=name)
    }
}

private fun gleam(d:Float, width:Float) = exp(-d*d/(width*width))

/** A continuous convex bevel around the two wings and the recessed heel. */
internal fun dartMesh(ink:Boolean):MeshResource = with(Relief()) {
    val outline = dartOutline()
    val n = outline.size
    fun layer(r:Float,z:Float) {
        for ((u,v) in outline) {
            val x = (u-DART_CENTER)*r
            val y = (v+DART_CENTER)*r
            val light = .62f*y - .78f*x
            val reflected = .64f*gleam(light-.5f,.19f) + .52f*gleam(light+.29f,.085f)
            val crown = .25f*gleam(x+y-.38f,.14f) + .10f*gleam(x+y+.38f,.20f)
            val bevel = gleam(r-.86f,.03f)*(.28f + .24f*cos(9*(x+y)))
            val shade = (reflected + crown + bevel - .52f*gleam(r-.95f,.05f)).coerceIn(0f,1f)
            val rgb = if(ink) blend(0xc0d9eb,0xffffff,shade)
                      else blend(0xabb9d4,0xffffff,.5f+.5f*shade)
            vertex(x,y,z,rgb,r)
        }
        if(vertices.size > n)join(n)
    }
    layer(.18f,if(ink) .132f else .084f)
    layer(.36f,if(ink) .123f else .081f)
    layer(.52f,if(ink) .111f else .079f)
    layer(.63f,if(ink) .098f else .076f)
    layer(.72f,if(ink) .083f else .073f)
    layer(.80f,if(ink) .070f else .069f)
    layer(.836f,.065f)
    layer(.86f,.062f)
    layer(.89f,.058f)
    layer(.925f,.052f)
    layer(.96f,.040f)
    layer(1f,.01f)
    if(ink) {
        // Continuous meniscus from the convex face to the underside, without a metal band.
        layer(1.010f,-.010f)
        layer(1.014f,-.030f)
        layer(1.011f,-.052f)
        layer(1.001f,-.073f)
        layer(.979f,-.093f)
        layer(.944f,-.110f)
        layer(.885f,-.126f)
        layer(.77f,-.138f)
        layer(.58f,-.145f)
        layer(.34f,-.151f)
        cap(n,-.153f,0xe1f4ff,true)
    } else {
        layer(1f,-.025f)
        layer(.97f,-.055f)
        layer(.92f,-.07f)
        cap(n,-.07f,0xcdd2df,true)
    }
    cap(n,if(ink) .135f else .085f,if(ink) 0xdcecf4 else 0xffffff)
    mesh(if(ink) "Crystal" else "Dart")
}

/** Narrow polished lip and a second, unfilled copy for the brief action ripple. */
internal fun dartEdge(ripple:Boolean = false):MeshResource = with(Relief()) {
    val outline = dartOutline()
    fun layer(r:Float, base:Int, shine:Float, z:Float=.06f) {
        for ((u,v) in outline) {
            val x=(u-DART_CENTER)*r
            val y=(v+DART_CENTER)*r
            val streak = .46f + .27f*cos(11f*(x+y)) + .33f*sin(12f*(y-x))
            val spec = blend(base,0xffffff,(shine*streak).coerceIn(0f,1f))
            vertex(x,y,z,spec)
        }
        if(vertices.size>outline.size)join(outline.size)
    }
    if(ripple) {
        layer(.981f,0xffffff,0f)
        layer(1.023f,0xffffff,0f)
    } else {
        // Keep the polished lip just above the curved glass even at grazing angles.
        layer(.961f,0x71909e,.3f,.0405f)
        layer(.975f,0xc1ebfa,1.5f,.0295f)
        layer(.987f,0xe6efff,1.6f,.0205f)
        layer(1.002f,0xa0bbd4,1.5f,.0095f)
        layer(1.011f,0x35495e,.6f,-.0115f)
    }
    mesh(if(ripple) "Echo" else "Silver")
}
