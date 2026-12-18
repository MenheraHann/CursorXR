package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class SceneTest {
    private val at = Pt(.03f, -.25f, -1.2f)
    private val s = Scene()
    private fun run(text: String, p: Pt = at) {
        val result = s.execute(text, p)
        assertFalse("$text → $result", result.startsWith("未"))
    }

    private fun rejected(text: String, p: Pt = at) {
        val before = s.items
        val selection = s.selected
        val history = s.canUndo
        val result = s.execute(text, p)
        assertTrue("$text → $result", result.startsWith("未"))
        assertEquals(before, s.items)
        assertEquals(selection, s.selected)
        assertEquals(history, s.canUndo)
    }

    @Test fun naturalLanguageHouseAndMovie() {
        run("在这里创建一个红色方块。")
        val box = s.items.single()
        assertEquals(Kind.BOX, box.kind)
        assertEquals(at, box.pos)
        assertEquals(0xFF5359, box.color)
        run("在他上面加一个蓝色三角形")
        val roof = s.items.last()
        assertEquals(Kind.TRIANGLE, roof.kind)
        assertEquals(at.copy(y = at.y + box.size), roof.pos)
        assertEquals(0x4185FF, roof.color)
        run("把它变成一座房子")
        val house = s.items.single()
        assertEquals(Kind.HOUSE, house.kind)
        assertEquals(at, house.pos)
        run("把海边的视频放在房子右边")
        val film = s.items.last()
        assertTrue(film.pos.x > house.pos.x + (house.size + film.size) / 2)
        assertTrue(film.playing && film.kind == Kind.VIDEO)
        assertEquals("sea", film.clip)
        run("暂停播放")
        assertFalse(s.items.last().playing)
        run("继续")
        assertTrue(s.items.last().playing)
        run("播放星空视频")
        assertEquals("space", s.items.single { it.kind == Kind.VIDEO }.clip)
        run("关闭视频")
        assertEquals(listOf(house), s.items)
        run("撤销")
        assertEquals("space", s.items.last().clip)
    }

    @Test fun letterOrderAndExplicitNouns() {
        run("给我弄个红方块")
        val box = s.items.single()
        run("在方块右边做一个绿色的球")
        val ball = s.items.last()
        assertEquals(0x3ADE9F, ball.color)
        assertTrue(ball.pos.x > box.pos.x)
        run("把方块改成蓝色")
        assertEquals(box.id, s.selected)
        assertEquals(0x4185FF, s.items.first().color)
        assertEquals(ball, s.items.last())
        run("把球移到方块左边")
        assertTrue(s.items.last().pos.x < box.pos.x)
        run("把它移到这里", at.copy(x = .54f))
        assertEquals(.54f, s.items.last().pos.x, 1e-6f)
    }

    @Test fun dragThenTalk() {
        run("请帮我放个盒子")
        val box = s.items.single()
        val moved = at.copy(x = .2f)
        assertTrue(s.move(box.id, at.copy(x = .1f)))
        assertTrue(s.move(box.id, moved, remember = false))
        assertEquals(moved, s.items.single().pos)
        run("在它上面放个屋顶")
        assertEquals(moved.x, s.items.last().pos.x, 1e-6f)
        run("撤销上一步")
        assertEquals(moved, s.items.single().pos)
        run("停，撤销刚才那步")
        assertEquals(box, s.items.single())
        run("撤销")
        assertTrue(s.items.isEmpty())
        assertFalse(s.canUndo)
    }

    @Test fun resizeRotateTranslateAndDelete() {
        run("创建圆柱体")
        val original = s.items.single()
        run("把它放大一倍")
        assertEquals(original.size * 2, s.items.single().size, 1e-5f)
        run("缩小一半")
        assertEquals(original.size, s.items.single().size, 1e-5f)
        run("往右旋转九十度")
        assertEquals(-PI.toFloat()/2, s.items.single().yaw, 1e-5f)
        run("把他移到左边")
        assertTrue(s.items.single().pos.x < at.x)
        run("向上移动十厘米")
        assertEquals(at.y + .1f, s.items.single().pos.y, 1e-5f)
        run("删除")
        assertTrue(s.items.isEmpty())
        run("撤销")
        assertEquals(original.id, s.selected)
    }

    @Test fun noPartialEditWhenTailIsNotUnderstood() {
        rejected("放个红方块，再画一张自己的肖像")
        run("在这里创建一个红色方块，然后在它上面放个蓝色三角")
        assertEquals(listOf(Kind.BOX, Kind.TRIANGLE), s.items.map { it.kind })
        run("撤销")
        assertTrue(s.items.isEmpty())
        assertFalse(s.canUndo)
    }

    @Test fun conservativeFailure() {
        rejected("在它上面加个屋顶")
        rejected("撤销")
        rejected("   ")
        rejected("红方块", at.copy(y = Float.NaN))
        run("创建一个盒子")
        listOf("别清空", "不要删除", "暂时不要创建一个三角形", "把这个放大衣", "删除圆柱体", "播放足球比赛视频", "给我找一个猫猫的视频", "在房子右边播放海边的视频").forEach { rejected(it) }
        rejected("把那辆车删掉")
        rejected("删除我的视频文件")
        assertFalse(s.select(100))
        assertFalse(s.move(100, at))
        assertFalse(s.move(s.selected!!, at.copy(z = Float.NEGATIVE_INFINITY)))
        assertTrue(s.select(null))
        rejected("把它移到这里")
        rejected("变成房子")
    }

    @Test fun namedVideoOnTheRight() {
        run("建一座小房子")
        run("在房子右边播放海边的视频")
        assertTrue(s.items.last().pos.x > at.x)
        run("暂停")
        run("继续播放")
        run("关闭")
        assertEquals(1, s.items.size)
        run("清空")
        run("撤回")
        assertEquals(Kind.HOUSE, s.items.single().kind)
    }

    @Test fun limitsAndSnapshots() {
        run("方块")
        val first = s.items
        repeat(19) { run("球") }
        rejected("圆柱")
        assertEquals(20, s.items.size)
        assertEquals(20, s.items.map { it.pos }.toSet().size)
        assertEquals(1, first.size)
        assertEquals(s.items.size, s.items.map { it.id }.toSet().size)
        val current = s.selected!!
        assertTrue(s.move(current, Pt(Float.MAX_VALUE, 100f, 10f)))
        assertEquals(Pt(12f, 6f, 10f), s.items.last().pos)
        run("清空场景")
        assertTrue(s.items.isEmpty())
        run("撤销")
        assertEquals(20, s.items.size)
    }

    @Test fun defaultSceneAndScreen() {
        run("创建橙色房子", at.copy(x = -.32f, z = -1.29f))
        run("创建绿色球", at.copy(x = .335f, z = -1.32f))
        s.select(null)
        s.sealInitial()
        rejected("撤销")
        val initial = s.items
        run("播放海边的视频")
        assertTrue(s.items.last().pos.y > initial.maxOf { it.pos.y + height(it) })
        run("撤销")
        assertEquals(initial, s.items)
        assertNull(s.selected)
        assertFalse(s.canUndo)
    }

    @Test fun shortcutsAndShortSpeech() {
        run("放个小球")
        run("做个小房子")
        run("创建黄色圆柱")
        run("向左移")
        run("向右移")
        run("改成蓝色")
        run("放大")
        run("缩小")
        run("旋转")
        run("删除")
        assertEquals(listOf(Kind.BALL, Kind.HOUSE), s.items.map { it.kind })
        run("播放星空视频")
        run("停")
        assertFalse(s.items.last().playing)
        run("继续")
        assertTrue(s.items.last().playing)
        run("关闭视频")
        run("清空")
        assertTrue(s.items.isEmpty())
    }

    @Test fun implicitAndExplicitRelations() {
        run("创建方块")
        run("在它上面再放个三角形")
        assertEquals(at.y + .18f, s.items.last().pos.y, 1e-6f)
        run("把它变成房子")
        assertEquals(Kind.HOUSE, s.items.single().kind)
        run("右边放个球")
        assertTrue(s.items.last().pos.x > s.items.first().pos.x)
        run("再来一个")
        run("把第一个球改成白色")
        assertEquals(s.items[1].id, s.selected)
        assertEquals(0xF4F6FF, s.items[1].color)
        val before = s.items[1].pos.x
        run("向左移动二十五厘米")
        assertEquals(before - .25f, s.items[1].pos.x, 1e-5f)
    }

    @Test fun acceptedPlanSteps() {
        run("创建红色方块20厘米，在红色方块上面创建蓝色三角形24厘米，选择红色方块，把它改成绿色")
        val base = s.items.first()
        assertEquals(.2f, base.size, 1e-6f)
        assertEquals(.24f, s.items.last().size, 1e-6f)
        assertEquals(0x3ADE9F, base.color)
        run("复制绿色方块，把它向右移动10厘米，把它向右旋转90度")
        assertEquals(-PI.toFloat()/2, s.items.last().yaw, 1e-5f)
        run("在绿色方块右面播放海边视频，把视频放大，暂停播放")
        val movie = s.items.last()
        assertTrue(movie.size > .78f)
        assertFalse(movie.playing)
        run("把视频移到这里")
        assertEquals(at, s.items.last().pos)
        assertFalse(s.items.last().playing)
    }

    @Test fun spawnIndependentPointer() {
        run("创建一个光标")
        run("在它右边创建一个紫色光标")
        assertTrue(s.items.all { it.kind==Kind.CURSOR })
        assertEquals("紫色光标",s.items.last().shortName())
        assertTrue(s.items.last().pos.x > s.items.first().pos.x)
        run("撤销")
        assertEquals(Kind.CURSOR,s.items.single().kind)
    }

    @Test fun freePlacementAvoidsOccupiedPointsWithoutSnappingBackToTheBench() {
        for (point in listOf(Pt(.74f, .2f, -1.98f), Pt(-.12f, -.48f, -.73f))) {
            run("在这放一个三角", point)
            assertEquals(point, s.items.last().pos)
            run("在这里做个方块", point)
            val beside = s.items.last().pos
            assertNotEquals(point.x, beside.x)
            assertEquals(point.z, beside.z, 0f)
            assertEquals(point.y, beside.y, 0f)
            val moved = point.copy(x = -.55f)
            run("把它放到这", moved)
            assertEquals(moved, s.items.last().pos)
        }
    }
}
