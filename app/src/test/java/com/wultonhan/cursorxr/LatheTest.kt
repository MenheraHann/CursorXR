package com.wultonhan.cursorxr

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class LatheTest {
    private val extremes=(0 until 64).map { mask ->Profile.from(List(6){if((mask shr it) and 1==0)18 else 100}) }
    private val shapes=listOf(Profile.CLASSIC, Profile.FLASK, Profile.JAR, Profile.TRUMPET)+extremes
    @Test fun monotoneBetweenAllPairsOfKnots(){
        for(profile in shapes){
            val d=profile.values()
            val curve=Meridian(profile)
            for(i in 0..5)assertEquals(d[i].toFloat(),curve.diameter(i/5f),.0001f)
            for(i in 0..4){
                var previous=d[i].toFloat()
                for(j in 1..125){
                    val g=curve.diameter((i+j/125f)*.2f)
                    assertTrue(g in (min(d[i],d[i+1])-.0001f)..(max(d[i],d[i+1])+.0001f))
                    assertTrue(if(d[i]<=d[i+1])g>=previous-.0001f else g<=previous+.0001f)
                    previous=g
                }
            }
            assertEquals(curve.diameter(0f),curve.diameter(-1f))
            assertEquals(curve.diameter(1f),curve.diameter(2f))
        }
    }
    @Test fun aFastStrokeFillsSkippedKnotsInEitherDirection(){
        val p=Profile.CLASSIC
        fun stroke(first:ProfilePoint,last:ProfilePoint)=profileStroke(profileStroke(p,null,first),first,last)
        val foot=ProfilePoint(0,30)
        val lip=ProfilePoint(5,90)
        assertEquals(Profile(30,42,54,66,78,90),stroke(foot,lip))
        assertEquals(stroke(foot,lip),stroke(lip,foot))
        assertEquals(Profile.CLASSIC.copy(lip=18),profileStroke(p,null,ProfilePoint(5,0)))
        assertEquals(100,p.edit(3,110).shoulder)
        assertTrue(runCatching{profileStroke(p,null,ProfilePoint(-1,21))}.isFailure)
        assertTrue(runCatching{Profile.from(List(5){50})}.isFailure)
        assertTrue(runCatching{Profile.from(List(6){17})}.isFailure)
    }

    @Test fun closedVesselHasNoSplitsBadNormalsOrDegenerateFacesEvenAtExtremes(){
        for(profile in shapes)with(vessel(profile)){
            assertEquals(vertices.size,normals.size)
            assertTrue(vertices.size in 100..6000)
            assertEquals(0,triangles.size%3)
            assertEquals(2*vertices.size-4,triangles.size/3)
            assertTrue(vertices.all {it.y in 0f..VASE_HEIGHT && hypot(it.x,it.z)<=.50001f})
            assertTrue(normals.all { abs(it.x*it.x+it.y*it.y+it.z*it.z-1f)<1e-4f })
            assertEquals(-1f,normals.first().y)
            assertEquals(1f,normals.last().y)
            val edges=mutableSetOf<Long>()
            var signed=0.0
            fun add(a:Int,b:Int) {
                assertTrue(a!=b && a in vertices.indices)
                val edge=a.toLong()*vertices.size+b
                val back=b.toLong()*vertices.size+a
                if(!edges.remove(back))assertTrue(edges.add(edge))
            }
            for(i in triangles.indices step 3){
                val j=triangles[i];val k=triangles[i+1];val m=triangles[i+2]
                add(j,k);add(k,m);add(m,j)
                val a=vertices[j];val b=vertices[k];val c=vertices[m]
                val nx=(b.y-a.y)*(c.z-a.z)-(b.z-a.z)*(c.y-a.y)
                val ny=(b.z-a.z)*(c.x-a.x)-(b.x-a.x)*(c.z-a.z)
                val nz=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
                assertTrue(sqrt(nx*nx+ny*ny+nz*nz)>1e-8f)
                signed+=a.x*nx+a.y*ny+a.z*nz
            }
            assertTrue(edges.isEmpty())
            assertTrue(signed>0)
        }
    }
    @Test fun rejectMalformedSolid(){
        val start=Section(0f,0f)
        val end=Section(.1f,.4f)
        for(path in listOf(listOf(start),listOf(start,Section(1f,0f)),listOf(start,Section(0f,-.1f)),listOf(start,end,end),
            listOf(end,start,end),listOf(start,Section(Float.NaN,.3f)))){
            assertTrue(runCatching{lathe(path)}.isFailure)
        }
        assertTrue(runCatching{lathe(listOf(start,end),999)}.isFailure)
    }
}
