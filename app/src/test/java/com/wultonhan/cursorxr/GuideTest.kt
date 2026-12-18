package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    @Test fun onlyExplicitInvocationsCanStartPractice(){
        for(t in listOf("开始演示","带我体验","光标开始演示","打开新手引导","带我玩")){
            assertEquals(t,StudioCommand.TOUR,studioCommand(t))
        }
        for(t in listOf("不要开始演示","如何开始演示","搜索开始演示","查一下带我体验","开始演示吗")){
            assertNull(t,studioCommand(t))
        }
        assertEquals(StudioCommand.EXIT_TOUR,studioCommand("退出演示"))
        assertNull(studioCommand("停止展示"))
    }

    @Test fun unrelatedEventsDoNotCompleteSteps(){
        val lessons=Lesson.entries
        assertEquals(12,lessons.size)
        for((i,step) in lessons.withIndex()){
            val expected=lessons.getOrElse(i+1){Lesson.LISTEN}
            for(event in lessons){
                assertEquals(if(event==step)expected else step,step.after(event))
            }
        }
        assertTrue(Lesson.SHAPE.hint(null,false).contains("花瓶"))
        assertTrue(Lesson.LISTEN.hint(null,true).contains("格子"))
        assertTrue(Lesson.LAUNCH.requires(Kind.ROCKET))
        assertFalse(Lesson.LAUNCH.requires(Kind.WINDMILL))
        assertFalse(Lesson.WIND.requires(Kind.ROCKET))
        assertTrue(Lesson.WIND.requires(Kind.WINDMILL))
    }

    @Test fun gazeHandoffOnlyProtectsTheJustActivatedModelOnceDuringPractice() {
        val guard=GuideFocus()
        for((kind,step,next) in listOf(
            Triple(Kind.VASE,Lesson.SPIN,Lesson.ROCKET), Triple(Kind.ROCKET,Lesson.LAUNCH,Lesson.MILL),
            Triple(Kind.WINDMILL,Lesson.WIND,Lesson.MUSIC)
        )){
            val active=Item(8,kind,Pt(.1f,0f,-1f),.29f,0,running=true)
            fun arm()=guard.started(active,step,next,1000L)
            arm()
            assertTrue(guard.refocus(active,next,true,2200))
            assertFalse(guard.refocus(active,next,true,2240))
            arm()
            assertFalse(guard.refocus(active,next,false,2100))
            arm()
            assertFalse(guard.refocus(active.copy(id=7),next,true,2100))
            arm()
            assertFalse(guard.refocus(active.copy(running=false),next,true,2100))
            arm()
            assertFalse(guard.refocus(active,next,true,3700))
            arm()
            assertFalse(guard.refocus(active,null,true,1500))
            arm()
            assertFalse(guard.refocus(active,step,true,1300))
            guard.started(active,step,step,1100)
            assertFalse(guard.refocus(active,step,true,1300))
        }
    }
}
