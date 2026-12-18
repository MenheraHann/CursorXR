package com.wultonhan.cursorxr

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class StudioTest {
    private val aim=Aim(Pt(.1f,-.22f,-1.19f))
    private val classic=Profile.CLASSIC
    private fun scene(vararg commands:String)=Scene().apply{
        for(c in commands)assertFalse(c,execute(c,aim).startsWith("未"))
    }

    @Test fun workshopIsOptInAndDoesNotStealSettingsOrSearch() {
        for(c in listOf("打开工作台","给我打开界面","请帮我打开建模工作台","打开UI","我要建模","开始建模","打开工具箱"))
            assertEquals(c,StudioCommand.OPEN,studioCommand(c))
        for(c in listOf("收起工作台","关闭面板","关掉建模界面","把工作台收起来"))
            assertEquals(c,StudioCommand.CLOSE,studioCommand(c))
        for(c in listOf("打开设置","打开模型设置","百度搜索工作台","不要打开工作台","怎么建模","如何打开界面","把它放到这里"))
            assertNull(c,studioCommand(c))
        for(c in listOf("小光标过来击掌","光标飞过来","Cursor飞过来","来我手边","请靠近我","过来一下"))
            assertEquals(c,StudioCommand.GREET,studioCommand(c))
        assertEquals("光标右边",withoutAddress("光标右边"))
        assertEquals("打开建模面板",spokenIntent("大开建磨面板"))
        assertEquals("打开建模工作台",spokenIntent("那开建模工作台"))
        assertEquals("过来击掌",spokenIntent("过来机掌"))
        assertEquals("瓶身胖一点",spokenIntent("平身胖一点"))
        assertEquals("建一座风车",spokenIntent("建一作风车"))
        for(c in listOf("我想搜索过来机掌","不要建一作风车","大开建磨面板是什么","打开网页","平身胖一点在哪里"))
            assertEquals(c,spokenIntent(c))
    }

    @Test fun completeStudioPhrasesCorrectWithoutRewritingQuestionsOrSearches(){
        assertEquals(StudioCommand.OPEN,studioCommand(spokenIntent("打开工座台")))
        assertEquals(StudioCommand.ENABLE_EFFECTS,studioCommand(spokenIntent("打开互动音响")))
        assertEquals(StudioCommand.MUTE_EFFECTS,studioCommand(spokenIntent("关闭互动音响")))
        assertEquals(Kind.ROCKET,scene(spokenIntent("创建医美火箭")).items.single().kind)
        for(line in listOf("搜索打开互动音响","不要创建医美火箭","如何打开工座台","帮我查医美","打开音响")){
            assertEquals(line,spokenIntent(line))
        }
    }

    @Test fun placementTracksViewYawAndNeverChasesGaze() {
        val eye=Pt(1.3f,.16f,-.37f)
        for(angle in listOf(-3.14f,-1.53f,.01f,1.5708f,3.14f)){
            val look=LookPose(eye,Pt(-sin(angle),0f,-cos(angle)),false)
            val axes=ViewAxes.capture(look)!!
            val s=Scene()
            val w=Workshop.place(look,null)
            val center=axes.local(w.point)
            assertEquals(.384f,center.x,.0001f)
            assertEquals(-1.29f,center.z,.0001f)
            for(kind in listOf(Kind.VASE,Kind.ROCKET,Kind.WINDMILL)) {
                val spot=w.creation(s.items,kind)
                assertEquals("已创建"+kind.label,s.execute("创建"+kind.label,spot))
                assertEquals(spot.point,s.items.last().pos)
            }
            val local=s.items.map{axes.local(it.pos)}
            assertEquals(3,local.map{(it.x*1000).roundToInt()}.toSet().size)
            assertTrue(local.all{abs(it.z+1.47f)<.001f && it.x<0f})
            val right=s.items.first().copy(pos=axes.offset(eye,.4f,-1.2f))
            val other=Workshop.place(look,right)
            assertEquals(-1,other.side)
            assertEquals(-.384f,axes.local(other.point).x,.0001f)
        }
    }

    @Test fun oneTraceOneUndoEvenForSeveralHundredSamples() {
        val s=scene("给我捏一个青色花瓶")
        val id=s.selected!!
        val group=Scene.UndoGroup()
        assertFalse(s.sculpt(id,classic,group))
        for(i in 0 until 500) s.sculpt(id,classic.edit(i%6,18+i%82),group)
        assertNotEquals(classic,s.items.single().profile)
        assertEquals("已撤销",s.execute("撤销",aim))
        assertEquals(classic,s.items.single().profile)
        s.execute("创建红色火箭",aim)
        assertFalse(s.sculpt(id,Profile.JAR,group))
        assertFalse(s.sculpt(s.selected!!,Profile.JAR,group))
        assertEquals("已撤销",s.execute("撤销",aim))
        assertFalse(s.sculpt(99,Profile.JAR,group))
        assertEquals("已撤销",s.execute("撤销",aim))
        assertTrue(s.items.isEmpty())
    }

    @Test fun localShapesEditBoundariesAndCopyAreIndependent(){
        val s=scene("做一个细口花瓶","把瓶口放大一点","瓶身瘦一点")
        assertEquals(Profile.FLASK.copy(lip=40,belly=80),s.items.single().profile)
        assertEquals("已创建花瓶",s.execute("复制它",aim))
        repeat(12){s.execute("把瓶口收窄一点",aim)}
        assertEquals(40,s.items[0].profile.lip)
        assertEquals(18,s.items[1].profile.lip)
        assertTrue(s.execute("瓶口变细一点",aim).startsWith("未改变"))
        assertEquals("已撤销",s.execute("撤销",aim))
        assertEquals(26,s.items[1].profile.lip)
        assertEquals(Kind.VASE,scene("做个白色陶瓷瓶").items.single().kind)
        assertEquals(Profile.TRUMPET,scene("建一个大口花瓶").items.single().profile)
        assertEquals(Profile.JAR,scene("做一个直筒花瓶").items.single().profile)
    }

    @Test fun switchAndDropAreReversibleAndDoNotAccumulateAltitude(){
        val s=scene("在这里造一枚红色火箭")
        val base=s.items.first()
        s.sealInitial()
        for(i in 1..10){
            assertEquals("火箭升空",s.execute("让火箭飞起来",aim))
            assertEquals("火箭升空",s.execute("发射火箭",aim))
            val flight=s.items.first()
            assertTrue(flight.running)
            assertEquals(base.pos.y+flight.lift,flight.pos.y,1e-5f)
            assertEquals("火箭着陆",s.execute("降落",aim))
            assertEquals(base.pos.y,s.items.first().pos.y,1e-5f)
            assertEquals(0f,s.items.first().lift)
        }
        s.execute("起飞",aim)
        val delta=s.items.single().lift
        val point=Pt(.4f,.76f,-1f)
        assertTrue(s.move(base.id,point))
        s.execute("火箭降落",aim)
        assertEquals(point.copy(y=point.y-delta),s.items.single().pos)
        s.execute("撤销",aim)
        assertTrue(s.items.single().running)
        assertEquals(point,s.items.single().pos)
        assertNull(base.copy(pos=Pt(0f,5.99f,0f)).switched(true))
    }

    @Test fun namedAndPointedObjectsDoNotSwapSilently() {
        val s=scene("建一座风车","创建火箭","做一个花瓶","创建方块")
        val before=s.items
        for(c in listOf("启动这个风车","这个风车转起来","发射这个火箭","把这个瓶口收窄一点","启动它","别发射火箭"))
            assertTrue(c,s.execute(c,aim).startsWith("未"))
        assertEquals(before,s.items)
        assertEquals("风车已启动",s.execute("启动风车",aim))
        assertTrue(s.items.first().running)
        assertEquals("风车已停下",s.execute("停止风车",aim))
        assertEquals("火箭升空",s.execute("发射火箭",aim))
        assertEquals("正在旋转展示",s.execute("展示花瓶",aim))
        assertTrue(s.items[2].running)
        assertEquals("已停止展示",s.execute("停止展示",aim))
        assertFalse(s.items[2].running)
        s.execute("创建一个黄色火箭",aim)
        s.select(1)
        assertTrue(s.execute("发射火箭",aim).startsWith("未确定"))
    }

    @Test fun profileAndMotorToolsUseLiveIdsAndRollbackTogether(){
        val s=scene("创建红色风车")
        val plan=Plan.decode("在风车旁边做一个长颈花瓶，转起来",
            """{"steps":[{"op":"add","shape":"花瓶","profile":[50,89,94,60,24,26],"ref":1,"side":"右"},{"op":"activate"}]}""",setOf(1))
        assertFalse(s.executeSteps(plan.actions,aim).startsWith("未"))
        val vase=s.items.last()
        assertEquals(Profile.FLASK,vase.profile)
        assertTrue(vase.running)
        val snapshot=spatialSnapshot(aim,s,0,"","")
        val json=snapshot["items"].asJsonArray[1].asJsonObject
        assertTrue(json.boolean("running"))
        assertEquals("[50,89,94,60,24,26]",json["profile"].toString())
        val control=Plan.decode("停掉展示", """{"steps":[{"op":"deactivate","ref":2}]}""",setOf(1,2))
        s.executeSteps(control.actions,aim)
        assertFalse(s.items.last().running)
        val from=s.items
        val failure=Plan.decode("修改花瓶", """{"steps":[{"op":"activate","ref":1},{"op":"profile","ref":1,"profile":[60,60,60,60,60,60]}]}""",setOf(1,2))
        assertTrue(s.executeSteps(failure.actions,aim).startsWith("未"))
        assertEquals(from,s.items)
        assertEquals(vase.id,s.selected)
        val profile=Batch(listOf(Step("选择它",profile=Profile.JAR)))
        assertEquals(2,bindDirectHit("调整这个花瓶的轮廓",aim.copy(hit=2),profile,s.items)!!.actions.single().id)
        assertNull(bindDirectHit("调整这个花瓶的轮廓",aim.copy(hit=1),profile,s.items))
        assertNull(bindDirectHit("让这个风车停下",aim.copy(hit=1),control,s.items))
        assertEquals("已撤销",s.execute("撤销",aim))
        assertEquals(vase,s.items.last())
        assertEquals("已撤销",s.execute("撤销",aim))
        assertEquals(Kind.WINDMILL,s.items.single().kind)
    }
    @Test fun malformedParametersAreRejectedWithoutCoercion(){
        for(step in listOf(
            """{"op":"add","shape":"火箭","profile":[36,45,46,77,78,88]}""",
            """{"op":"profile","profile":[1,78,94,76,36,46]}""",
            """{"op":"profile","profile":[18,78,94,76,36,101]}""",
            """{"op":"profile","profile":[18,78,94,76,36]}""",
            """{"op":"profile","profile":[18,78,94,76,36,46.5]}""",
            """{"op":"profile","profile":["18",78,94,76,36,46]}""",
            """{"op":"profile","profile":[18,78,94,76,36,46],"scale":1}""",
            """{"op":"activate","ref":91}""",
            """{"op":"deactivate","ref":1,"url":"x"}""",
            """{"op":"activate","ref":2,"profile":[18,78,94,76,36,46]}"""
        ))assertTrue(step,runCatching { Plan.decode("改动轮廓","""{"steps":[$step]}""",setOf(1,2)) }.isFailure)
    }
}
