package com.wultonhan.cursorxr

import org.junit.Test
import org.junit.Assert.*
import java.util.UUID
import kotlin.math.*

class SpaceCommandTest {
    private val origin=Pt(0f,0f,0f)
    private val front=Pt(0f,0f,-1f)
    private fun room():RoomSense{
        val room=RoomSense()
        val quad=intArrayOf(0,1,2,2,3,0)
        room.update(UUID.randomUUID(),true,RoomPatch.create(
            floatArrayOf(-.6f,-.73f,-1.2f,.6f,-.73f,-1.2f,.6f,-.73f,-.4f,-.6f,-.73f,-.4f),quad,"桌面"))
        room.update(UUID.randomUUID(),true,RoomPatch.create(
            floatArrayOf(2f,-1f,-1f,2f,-1f,1f,2f,1f,1f,2f,1f,-1f),quad,"墙面"))
        return room
    }
    @Test fun realDeskCanBeNamedAndTargeted(){
        val room=room()
        val s=Scene()
        val cmd=placement("在这张桌子上创建一个红色方块")
        assertEquals("桌面",cmd.surface)
        val hand=resolveAim(origin,Pt(.25f,-.73f,-.8f),s.items,room=room,input="hand")!!
        assertEquals("桌面",hand.target)
        val chosen=namedTarget(room,cmd.surface!!,hand,null)!!
        assertEquals(hand,chosen)
        assertFalse(s.execute(cmd.text,chosen).startsWith("未"))
        assertEquals(.25f,s.items.single().pos.x,.001f)
        assertEquals(-.724f,s.items.single().pos.y,.001f)
        assertNull(namedTarget(room,"地面",hand,null))
        assertEquals("把它移到这里",placement("把它放到桌上").text)
        assertEquals("把网页移到这里",placement("把网页贴在墙上").text)
        assertEquals("把网页移到这里",placement("把网页放在墙上").text)
    }
    @Test fun sidewaysWallAndScreens(){
        val room=room()
        val ray=Pt(1f,0f,0f)
        val h=resolveAim(origin,ray,emptyList(),room=room,input="eye")!!
        assertEquals("墙面",h.target)
        assertEquals(-PI.toFloat()/2,h.yaw,.001f)
        val cmd=placement("在墙上放个页面")
        assertEquals(PageAction.OPEN,webCommand(cmd.text)?.action)
        val screen=Page(null,h.place(.86f,.5f,true,true),key=1,yaw=h.yaw)
        assertEquals(1.975f,screen.position.x,.001f)
        assertEquals(1,resolveAim(origin,ray,emptyList(),listOf(screen),room)?.pageKey)
        val movie=placement("在墙上播放星空视频")
        val s=Scene()
        assertFalse(s.execute(movie.text,h).startsWith("未"))
        val video=s.items.single()
        assertEquals(Kind.VIDEO,video.kind)
        assertEquals(screen.position.x,video.pos.x,.001f)
        assertEquals(h.yaw,video.yaw,.001f)
        assertEquals(video.id,resolveAim(origin,ray,s.items,room=room)?.hit)
    }
    @Test fun realWallOccludesFartherObject(){
        val room=room()
        val model=Item(9,Kind.BOX,Pt(2.6f,-.1f,0f),.2f,0)
        val dir=Pt(1f,0f,0f)
        assertEquals("墙面",resolveAim(origin,dir,listOf(model),room=room)?.target)
        assertEquals(9,resolveAim(origin,dir,listOf(model.copy(pos=Pt(1f,-.1f,0f))),room=room)?.hit)
        room.clear()
        assertEquals(9,resolveAim(origin,dir,listOf(model),room=room)?.hit)
    }
    @Test fun fullTurnWithNoRoomTracking(){
        val eyes=Perception(RoomSense())
        val head=LookPose(Pt(1f,0f,1f),Pt(0f,0f,1f),false)
        eyes.look=head
        val aim=eyes.gaze(emptyList(),emptyList())!!
        assertEquals("head",aim.input)
        assertEquals(Pt(1f,0f,2.25f),aim.point)
        val s=Scene()
        s.execute("在这里创建一个球",aim)
        assertEquals(aim.point,s.items.single().pos)
        eyes.look=head.copy(eyes=true)
        assertEquals("eye",eyes.gaze(s.items,emptyList())!!.input)
        eyes.clear()
        assertNull(eyes.gaze(s.items,emptyList()))
    }
    @Test fun preserveNonSpatialUses(){
        for(t in listOf("回到桌面","返回系统桌面","打开系统桌面","帮我搜索在桌上","在它上面放个球"))assertEquals(t,placement(t).text)
        assertTrue(placement("在我看的地方放个网页").useLook)
        assertEquals("在这里放个网页",placement("在我看的地方放个网页").text)
    }
    @Test fun sampleLocksHandsOverLook(){
        val refs=References()
        val finger=Aim(Pt(.4f,0f,-3f),input="hand")
        val eye=Aim(front,input="eye")
        refs.sample(finger,0)
        refs.begin()
        refs.observe("在这里",eye,300)
        assertEquals(finger,refs.take("在这里放个球",eye,2100))
        refs.begin()
        refs.observe("在这里",eye,3000)
        assertEquals(eye,refs.take("在这里放个球",eye,3200))
    }
    @Test fun previewOutlinesDoNotShowInteriorPlaneDiagonalsOrPeople(){
        val scene=room()
        assertEquals(8,scene.outline(origin).size)
        val p=RoomPatch.create(floatArrayOf(0f,0f,-1f,1f,0f,-1f,0f,1f,-1f),intArrayOf(0,1,2),semantics=arrayOf("","桌面","桌面"))!!
        assertTrue(p.outline(32).isEmpty())
        scene.clear()
        assertTrue(scene.outline(origin).isEmpty())
    }
}
