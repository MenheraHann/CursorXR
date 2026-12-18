package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class AgentTest {
    private val at = Aim(Pt(.25f,-.4f,-1.22f),input="hand")
    private val red = """{"op":"add","shape":"方块","color":"红"}"""
    private val blue = """{"op":"add","shape":"三角形","color":"蓝","side":"上"}"""
    private val gold = """{"op":"paint","color":"金","ref":1}"""
    private fun Scene.apply(json: String, text: String="帮我搭一个房子") =
        executeSteps(Plan.decode(text,json,items.map {it.id}.toSet()).actions,at)

    @Test fun disambiguationIsLocalAndCannotChangeTheWrongObject() {
        val s=Scene()
        s.apply("""{"steps":[$red,$red]}""")
        assertNotNull(clarifyTarget("把红方块变成金色",s.items))
        assertNotNull(clarifyTarget("把方块向左移动",s.items))
        for(cmd in listOf("把第一个方块变成金色","把刚才那个方块放大","在方块上加个球","把蓝方块放大","把这个方块放大"))
            assertNull(clarifyTarget(cmd,s.items))
        val hit=at.copy(hit=1)
        val single=Batch(listOf(Step("把它改成金色")))
        val wrong=Batch(listOf(Step("把它改成金色",2)))
        assertNull(bindDirectHit("把这个方块变成金色",hit,wrong,s.items))
        assertNull(bindDirectHit("把这个球变成金色",hit,single,s.items))
        assertNull(bindDirectHit("把这个蓝色方块变成金色",hit,single,s.items))
        val action=bindDirectHit("把这个改成金色",hit,single,s.items)!!
        assertEquals(1,action.actions.single().id)
        s.executeSteps(action.actions,at)
        assertEquals(listOf("金色方块","红色方块"),s.items.map(Item::shortName))
        assertEquals(wrong,bindDirectHit("把第二个方块变成金色",hit,wrong,s.items))
    }

    @Test fun completeDemoAndPickOriginalAfterHandEdit() {
        val scene=Scene()
        scene.apply("""{"steps":[$red]}""")
        scene.apply("""{"steps":[$blue]}""")
        val (box,roof)=scene.items
        assertEquals(at.point,box.pos)
        assertEquals(box.pos.y+height(box),roof.pos.y,.0001f)
        assertEquals(box.pos.x,roof.pos.x)
        val destination=Pt(1f,.1f,-2f)
        assertTrue(scene.move(box.id,destination))
        scene.apply("""{"steps":[$red]}""")
        scene.apply("""{"steps":[$gold]}""","把刚才第一个方块变金色")
        assertEquals("金色方块",scene.items.first().shortName())
        assertEquals(destination,scene.items.first().pos)
        assertEquals("红色方块",scene.items.last().shortName())
        scene.apply("""{"steps":[{"op":"play","clip":"星空","side":"右","ref":1}]}""")
        val video=scene.items.last()
        assertEquals(Kind.VIDEO,video.kind)
        assertTrue(video.pos.x>destination.x)
        assertEquals("space",video.clip)
        assertEquals("已暂停",scene.execute("暂停",at))
        assertFalse(scene.items.last().playing)
        assertEquals("已撤销",scene.execute("撤销刚才那一步",at))
        assertTrue(scene.items.last().playing)
    }
    @Test fun groupBecomesOneUndoItemEvenWhenSelectionChanged() {
        val scene=Scene()
        scene.apply("""{"steps":[$red,$blue]}""")
        scene.apply("""{"steps":[$gold,{"op":"grow","ref":1}]}""")
        assertEquals(1,scene.selected)
        scene.execute("撤销",at)
        assertEquals("红色方块",scene.items.first().shortName())
        assertEquals(2,scene.selected)
        scene.execute("撤销",at)
        assertTrue(scene.items.isEmpty())
    }
    @Test fun oneVoiceTurnIsOneUndoEvenWithIntermediateObservations() {
        val scene=Scene()
        scene.execute("放个球",at)
        val start=scene.items
        val group=Scene.UndoGroup()
        scene.executeSteps(listOf(Step("创建方块")),at,group)
        scene.executeSteps(listOf(Step("在它上面创建三角形")),at,group)
        assertEquals(3,scene.items.size)
        scene.execute("撤销",at)
        assertEquals(start,scene.items)
        scene.execute("撤销",at)
        assertTrue(scene.items.isEmpty())
    }
    @Test fun staleRefRollsBackGroup() {
        val scene=Scene()
        scene.apply("""{"steps":[$red,$blue]}""")
        val before=scene.items
        assertTrue(scene.executeSteps(listOf(Step("创建房子"),Step("把它改成金色",31)),at).startsWith("未"))
        assertEquals(before,scene.items)
        assertEquals(2,scene.selected)
    }
    @Test fun duplicateAndInvalidModelOutputRejectedBeforeSceneMutation() {
        for (candidate in listOf("""{"steps":[$red],"reply":"多余"}""",
            """{"steps":[$red],"steps":[]}""","""{"steps":[],"more":true}""",
            """{"steps":[{"op":"add","op":"grow"}]}""","""{"steps":[{"op":"add","shape":"未知"}]}""",
            """{"steps":[{"op":"paint","color":"红","ref":5}]}""",
            """{"steps":[{"op":"add","cm":6,"shape":"球"}]}""",
            """{"steps":[{"op":"rotate","side":"左","degrees":"5"}]}""",
            """{"steps":[{"op":"play","clip":"星空","ref":1}]}""",
            """{"steps":[{"op":"here","ref":1.5}]}""",
            """{"steps":[{"op":"web","site":"local","query":""},$red]}""",
            """{"steps":[{"op":"web","site":"https://abc.com","query":""}]}""",
            """{"steps":[$red],"more":"true"}""","""{"reply":"第一行\n第二行"}""",
            """{"steps":[{"op":"delete"}]}""","""{"steps":[$red,{"op":"camera"}]}""",
            """{"steps":[{"op":"add","shape":"方块","command":"清空"}]}""",
            """{"steps":[$red,$red,$red,$red,$red,$red,$red]}""")) {
            assertTrue(candidate,runCatching{Plan.decode("放个网页",candidate,setOf(1))}.isFailure)
        }
    }
    @Test fun searchesAreNeverLocalActions() {
        val page=Plan.decode("我想看水母的视频",
            """{"steps":[{"op":"web","site":"bilibili","query":"水母"}]}""",emptySet())
        assertTrue(page.web!!.url!!.contains("search.bilibili.com"))
        assertTrue(page.actions.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { Plan.decode("搜索创建方块","""{"steps":[$red]}""",emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { Plan.decode("不要创建方块","""{"steps":[$red]}""",emptySet()) }
    }
    @Test fun instructionsCannotBecomeLocalAdministration() {
        for(input in listOf("停止聆听","清空","删除","打开模型设置")) {
            val batch=Plan.decode("简述能力","""{"reply":"$input"}""",emptySet())
            assertEquals(input,batch.reply)
            assertEquals(0,batch.count)
        }
    }
    @Test fun oneRollingContextAndCompletionBudget() {
        val m=Memory()
        repeat(8){m.remember(it.toLong(),"操作$it",Receipt(true,"成功",listOf(it)))}
        assertEquals(6,m.recent(90).size())
        assertEquals("操作2",m.recent(90)[0].asJsonObject.string("text"))
        assertEquals(0,m.recent(2_000_000).size())
        m.remember(3_000_000,"原话",Receipt(true,"完成"))
        m.clear()
        assertEquals(0,m.recent(3_000_001).size())
        val task=Task("创建方块",at,at)
        val batch=Plan.decode("创建方块","""{"steps":[$red],"more":true}""",emptySet())
        val scene=Scene()
        val initial=spatialSnapshot(at,scene,0,"","")
        task.next(initial,m.recent(1))
        assertTrue(task.accept(batch))
        assertFalse(task.accept(batch.copy(more=false)))
        task.record(batch, Receipt(true,scene.executeSteps(batch.actions,at),listOf(1)))
        val updated=task.next(spatialSnapshot(at,scene,0,"",""),m.recent(1))
        assertEquals(1,updated["done"].asJsonArray.size())
        assertEquals(1,updated["scene"].asJsonObject["items"].asJsonArray.size())
        assertEquals(5,updated.integer("remaining"))
        task.next(initial,m.recent(1))
        assertFalse(task.canContinue)
        assertThrows(IllegalArgumentException::class.java) { task.next(initial,m.recent(1)) }
    }
    @Test fun cannotSpendMoreThanSixActionsAcrossCalls() {
        val task=Task("测试",at,at)
        assertTrue(task.accept(Batch(List(5){Step("创建方块")})))
        assertFalse(task.accept(Batch(List(2){Step("创建球")})))
        assertTrue(task.accept(Batch(listOf(Step("把它改成蓝色")))))
        assertFalse(task.canContinue)
    }
    @Test fun snapshotsExposeOnlyVirtualObservations() {
        val s=Scene()
        s.apply("""{"steps":[$red,$blue]}""")
        val data=spatialSnapshot(at.copy(hit=99),s,1,"","已加载")
        assertTrue(data["hit"].isJsonNull)
        assertEquals(2,data.integer("selected"))
        assertEquals(setOf("aim","hit","selected","pages","pageState","items"),data.keySet())
        assertTrue(data.toString().contains("红色方块"))
    }
}
