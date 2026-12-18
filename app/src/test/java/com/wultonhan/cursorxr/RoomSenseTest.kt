package com.wultonhan.cursorxr

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class RoomSenseTest {
    private val origin=Pt(0f,0f,0f)
    private val front=Pt(0f,0f,-1f)
    private val square=intArrayOf(0,1,2,2,3,0)
    private fun wall(z:Float, plane:String?="墙面", tags:Array<String>?=null)=RoomPatch.create(
        floatArrayOf(-1f,-1f,z,1f,-1f,z,1f,1f,z,-1f,1f,z),square,plane,tags,2f,2f)!!

    @Test fun hitRealGeometryBeyondAirPlaneAndAfterTurning() {
        val room=RoomSense()
        room.update(UUID.randomUUID(),true,wall(-3.2f))
        room.update(UUID.randomUUID(),true,wall(2f))
        val a=room.hit(origin,Pt(0f,0f,-2f))!!
        assertEquals(-3.2f,a.point.z,.001f)
        assertEquals(1f,a.normal.z,.001f)
        val b=room.hit(origin,Pt(0f,0f,3f))!!
        assertEquals(2f,b.point.z,.001f)
        assertEquals(-1f,b.normal.z,.001f)
        assertEquals(b.point,room.nearest("墙壁",origin)?.point)
    }
    @Test fun tableUsesRealSurfaceHeightAndNames(){
        val room=RoomSense()
        val top=RoomPatch.create(floatArrayOf(-.6f,-.73f,-1.2f,.6f,-.73f,-1.2f,
            .6f,-.73f,-.4f,-.6f,-.73f,-.4f), square,"桌面")
        room.update(UUID.randomUUID(),true,top)
        val h=room.hit(origin,Pt(0f,-.73f,-.8f))!!
        assertEquals("桌面",h.label)
        assertEquals(-.73f,h.point.y,.0001f)
        assertEquals(1f,h.normal.y,.001f)
        assertEquals(h.point.y,room.nearest("茶几",origin)!!.point.y,.001f)
        assertNull(room.nearest("地面",origin))
    }
    @Test fun pointInsideBoundsButOutsideTriangleIsAMiss(){
        val room=RoomSense()
        val plane=RoomPatch.create(floatArrayOf(0f,0f,-1f,1f,0f,-1f,0f,1f,-1f),
            intArrayOf(0,1,2),"墙面")
        room.update(UUID.randomUUID(),true,plane)
        assertNull(room.hit(origin,Pt(.8f,.8f,-1f)))
        assertNotNull(room.hit(origin,Pt(.2f,.2f,-1f)))
        assertNull(room.hit(origin,Pt(.2f,.2f,0f)))
    }
    @Test fun trackedChangesAreBoundToUuidAndSession(){
        val room=RoomSense()
        val id=UUID.randomUUID()
        room.update(id,true,wall(-1.5f))
        room.update(id,true,wall(-2.5f))
        assertEquals(-2.5f,room.hit(origin,front)!!.point.z,.001f)
        room.update(id,true,null)
        assertNull(room.hit(origin,front))
        room.update(id,true,wall(-2.5f))
        room.clear()
        assertNull(room.nearest("墙面",origin))
        assertNull(room.hit(origin,front))
    }
    @Test fun meshInFrontOfWallWithVertexSemantics(){
        val room=RoomSense()
        room.update(UUID.randomUUID(),true,wall(-2.2f))
        room.update(UUID.randomUUID(),false,wall(-1.4f,null,arrayOf("柜子","门","柜子","柜子")))
        val h=room.hit(origin,front)!!
        assertEquals(-1.4f,h.point.z,.001f)
        assertEquals("柜子",h.label)
        assertNotNull(room.nearest("柜子",origin))
    }
    @Test fun planeWinsOverCoincidentMeshNoise(){
        val room=RoomSense()
        room.update(UUID.randomUUID(),false,wall(-2.195f,null))
        room.update(UUID.randomUUID(),true,wall(-2.2f))
        assertEquals("墙面",room.hit(origin,front)!!.label)
    }
    @Test fun nonPlaceableTrianglesAndInvalidTrackingRejected(){
        val room=RoomSense()
        room.update(UUID.randomUUID(),false,wall(-1f,null,arrayOf("","桌面","桌面","")))
        assertNull(room.hit(origin,front))
        assertNull(room.nearest("桌面",origin))
        assertNull(room.hit(origin,origin))
        assertNull(room.hit(origin,Pt(Float.NaN,0f,-1f)))
        assertNull(RoomPatch.create(FloatArray(9),intArrayOf(0,1,3),"桌面"))
        assertNull(RoomPatch.create(FloatArray(9){Float.NaN},intArrayOf(0,1,2)))
    }
}
