package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class FlightCommandTest {
    private val flight = FlightCommands()

    @Test fun singleLapsPreserveTheCruisePreference() {
        assertTrue(flight.cruising)
        assertEquals(0, flight.lapRequest)
        assertEquals(0, flight.holdRequest)
        for (line in listOf("飞一圈", "转一圈", "小光标，请你再飞一圈吧", "光标绕个圈", "再来一圈")) {
            assertTrue(line, flight.handle(line))
        }
        assertEquals(5, flight.lapRequest)
        assertTrue(flight.cruising)
        assertEquals(0, flight.holdRequest)
    }

    @Test fun stopAlwaysInterruptsEvenWhenCruiseIsAlreadyOff() {
        assertTrue(flight.handle("停止巡航"))
        assertFalse(flight.cruising)
        assertEquals(1, flight.holdRequest)
        assertTrue(flight.handle("飞一圈"))
        assertTrue(flight.handle("飞一圈"))
        assertFalse(flight.cruising)
        assertEquals(2, flight.lapRequest)
        assertTrue(flight.handle("停止巡航"))
        assertEquals(2, flight.holdRequest)
        assertFalse(flight.cruising)
        assertTrue(flight.handle("开始巡航"))
        assertTrue(flight.cruising)
        assertEquals(2, flight.holdRequest)
        assertEquals(2, flight.lapRequest)
    }

    @Test fun commonRecognitionVariants() {
        for (line in listOf("非一圈", "帮我飞一拳", "飞 1 圈", "再转个圈儿")) {
            assertTrue(line, flight.handle(line))
        }
        assertEquals(4, flight.lapRequest)
        for (line in listOf("悬停", "请原地旋停", "别飞了", "取消巡航", "关闭自动巡航模式", "暂停寻航")) {
            assertTrue(line, flight.handle(line))
            assertFalse(flight.cruising)
        }
        assertEquals(6, flight.holdRequest)
        for (line in listOf("开启自动巡航", "光标开始寻航", "恢复巡航模式", "继续飞行")) {
            flight.handle("悬停")
            assertTrue(line, flight.handle(line))
            assertTrue(flight.cruising)
        }
    }

    @Test fun objectRotationAndOtherCommandsPassThrough() {
        val scene = Scene()
        val at = Pt(0f, 0f, -1f)
        scene.execute("创建方块", at)
        val before = scene.items.single().yaw
        assertFalse(flight.handle("把它转一圈"))
        assertEquals("已旋转", scene.execute("把它转一圈", at))
        assertNotEquals(before, scene.items.single().yaw)
        for (line in listOf(
            "把这个光标转一圈", "帮我把球转一圈", "旋转一圈", "转一百八十度", "放大一圈",
            "搜索飞一圈", "我想看自动巡航的视频", "别开始巡航", "不要飞一圈", "取消停止巡航",
            "暂停", "停止", "继续", "停止扫描", "飞一圈然后创建一个方块"
        )) assertFalse(line, flight.handle(line))
        assertTrue(flight.cruising)
        assertEquals(0, flight.lapRequest)
        assertEquals(0, flight.holdRequest)
    }

    @Test fun lapMisheardAsBlackDoesNotRecolorTheSelection() {
        val scene=Scene()
        val at=Pt(0f,0f,-1.25f)
        scene.execute("创建红色方块",at)
        val before=scene.items.toList()
        for(text in listOf("飞一圈","黑一圈")) {
            if(!flight.handle(text))scene.execute(text,at)
        }
        assertEquals(2,flight.lapRequest)
        assertEquals(before,scene.items)
        assertFalse(flight.handle("把它变成黑色"))
    }

    @Test fun recognizerRevisionsProduceOneLapAtTheEndpoint() {
        val parser = Utterance()
        val line = "小光标，飞一圈"
        for (i in 0..line.length) assertTrue(parser.feed(line.take(i), false).isEmpty())
        repeat(2) { parser.feed(line, true).forEach { assertTrue(flight.handle(it)) } }
        assertEquals(1, flight.lapRequest)
    }
}
