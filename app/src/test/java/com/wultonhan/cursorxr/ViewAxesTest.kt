package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ViewAxesTest {
    private val eye=Pt(1.3f,.17f,-1.9f)
    private val point=Pt(2.55f,-.1f,-1.9f)
    private val view=ViewAxes.capture(LookPose(eye,Pt(1f,0f,0f),false))!!
    private val spoken=Aim(point,input="hand",viewer=eye,view=view)

    @Test fun allHeadingsKeepRightHorizontalAndTowardTheUserPositiveZ(){
        for(i in -12..12) {
            val angle=i*PI.toFloat()/12
            val look=Pt(-sin(angle),-.2f,-cos(angle))
            val axes=ViewAxes.capture(LookPose(eye,look,i%2==0))!!
            val local=axes.local(axes.offset(eye,.41f,-1.7f))
            assertEquals(.41f,local.x,.00001f)
            assertEquals(0f,local.y,.00001f)
            assertEquals(-1.7f,local.z,.00001f)
        }
        assertNull(ViewAxes.capture(null))
        assertNull(ViewAxes.capture(LookPose(eye,Pt(0f,1f,0f),true)))
    }

    @Test fun offAxisRoofMatchesItsBaseEvenAfterLookingAway(){
        val scene=Scene()
        val diagonal=spoken.copy(point=point.copy(z=point.z+.43f))
        assertEquals("已创建方块",scene.execute("放一个红色方块",diagonal))
        val box=scene.items.single()
        assertNotEquals(0f,box.yaw,1e-4f)
        assertEquals("已创建三角形",scene.execute("在它上面放一个蓝色三角形",Aim(Pt(0f,0f,-1f))))
        val roof=scene.items.last()
        assertEquals(box.yaw,roof.yaw,.00001f)
        assertEquals(box.pos.copy(y=box.pos.y+box.size),roof.pos)
    }

    @Test fun rightOfABoxAfterAQuarterTurnMatchesTheModelCoordinates(){
        val scene=Scene()
        scene.execute("放一个红色方块",spoken)
        val first=scene.items.single()
        scene.executeSteps(listOf(Step("在它右面播放星空视频",first.id)),spoken)
        val screen=scene.items.last()
        assertEquals(Kind.VIDEO,screen.kind)
        assertTrue(screen.pos.z>first.pos.z)
        assertEquals(first.pos.x,screen.pos.x,.00001f)
        assertEquals(Aim(screen.pos,viewer=eye).yaw,screen.yaw,.00001f)
        val payload=spatialSnapshot(spoken,scene,0,"播放中","")
        val items=payload["items"].asJsonArray
        val left=items[0].asJsonObject["p"].asJsonArray
        val right=items[1].asJsonObject["p"].asJsonArray
        assertEquals(0f,left[0].asFloat,.0001f)
        assertEquals(-1.25f,left[2].asFloat,.0001f)
        assertTrue(right[0].asFloat>left[0].asFloat)
        assertEquals(payload["aim"],left)
        assertFalse(payload.has("viewer"))
    }

    @Test fun rotatedMovesAndCopiesUseTheSameAxesAsSceneCreation(){
        val scene=Scene()
        scene.execute("创建方块",spoken)
        scene.execute("把它向左移动十厘米",spoken)
        val left=scene.items.single()
        assertEquals(point.z-.1f,left.pos.z,.00001f)
        scene.execute("把它往前移动十五厘米",spoken)
        assertEquals(point.x-.15f,scene.items.single().pos.x,.00001f)
        scene.execute("复制它",spoken)
        assertEquals(2,scene.items.size)
        assertTrue(scene.items.last().pos.z>left.pos.z)
        assertEquals(left.yaw,scene.items.last().yaw,.00001f)
    }
}
