package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class UtteranceTest {
    private val parser = Utterance()
    private val scene = Scene()
    private val at = Pt(.16f, -.25f, -1.17f)
    private fun partial(text: String, vararg expected: String) =
        assertEquals(text, expected.toList(), parser.feed(text, false))
    private fun finish(text: String, vararg expected: String) =
        assertEquals(text, expected.toList(), parser.feed(text, true))

    @Test fun spokenStepsExecuteOnce() {
        val a = "在这里做个方块"
        val b = "在它上面加一个蓝色三角形"
        val c = "把它向左移动十厘米"
        val whole = "光标，${a}然后${b}接着$c"
        val sent = mutableListOf<String>()
        for (i in 0..whole.length) {
            val prefix = whole.take(i)
            sent += parser.feed(prefix, false)
            partial(prefix)
            when {
                "接着" in prefix -> assertEquals(listOf(a, b), sent)
                "然后" in prefix -> assertEquals(listOf(a), sent)
                else -> assertTrue(sent.isEmpty())
            }
        }
        sent += parser.feed(whole, true)
        assertEquals(listOf(a,b,c), sent)
        finish(whole)
        partial(whole)
        for (line in sent) assertFalse(scene.execute(line, at).startsWith("未"))
        assertEquals(listOf(Kind.BOX, Kind.TRIANGLE), scene.items.map { it.kind })
        assertEquals(at.x - .1f, scene.items.last().pos.x, .0001f)
    }

    @Test fun revisingPreviousWordsDoesNotRepeatThem() {
        partial("在这做个红方快然")
        partial("在这做个红方快然后", "在这做个红方快")
        partial("在这里做一个红色方块再")
        partial("在这里做一个红色方块再在他上面放个三角")
        partial("在这里做一个红色方块再在他上面放个三角再帮", "在他上面放个三角")
        finish("在这儿做个红方块然后在它上面放一个三角形然后帮我改成黄色", "帮我改成黄色")
    }

    @Test fun cannotReplayOnRetraction() {
        partial("创建一个红方块然后", "创建一个红方块")
        partial("创建一个红方")
        partial("创建一个红方块")
        partial("创建一个蓝方块然后在它上面加个球")
        finish("创建一个蓝方块然后在它上面加个球")
    }

    @Test fun repeatedCommandIsDistinctAtDifferentPositions() {
        partial("放个球再")
        partial("放个球再放", "放个球")
        partial("放个球再放个球再来", "放个球")
        finish("放个球再放个球再来个球", "来个球")
        parser.reset()
        finish("放个球", "放个球")
    }

    @Test fun progressiveLocationRequests() {
        for (phrase in listOf("在这里做个方块", "在这放一个三角", "在那儿帮我来个红方块", "在这里做个小房子", "创建一个光标")) {
            parser.reset()
            partial("光标，$phrase")
            partial("光标，${phrase}再帮", phrase)
            finish("光标，${phrase}再帮我向左移", "帮我向左移")
            val result = Scene()
            assertFalse(result.execute("光标，$phrase", at).startsWith("未"))
            assertEquals(1, result.items.size)
            assertEquals(at, result.items.single().pos)
        }
    }

    @Test fun noAccidentalCursor() {
        partial("光标")
        finish("光标。")
        for (text in listOf("光标", "小光标！", "光标，光标", "光标，帮我")) {
            assertTrue(scene.execute(text, at).startsWith("未"))
        }
        assertTrue(scene.items.isEmpty())
        assertFalse(scene.execute("光标帮我创建一个小箭头", at).startsWith("未"))
        assertEquals(Kind.CURSOR, scene.items.single().kind)
    }

    @Test fun incompleteNegatedOrDangerousActionsWaitForEnd() {
        for (stem in listOf("在这做个", "在这做个红色", "不要创建方块", "删除这个方块", "撤销", "清空",
                "帮我看看这个房子", "在这里播放海边视频", "帮我搜索怎么做方块", "再给我画一张小房子的画")) {
            parser.reset()
            val raw = stem + "然后改蓝"
            partial(raw)
            finish(raw, raw)
        }
    }

    @Test fun externalCommandsRemainPlainText() {
        for (value in listOf("打开浏览器", "搜索 PICO 空间开发", "系统静音", "打开 https://example.org/?q=test")) {
            parser.reset()
            partial("光标，$value")
            finish("光标，$value", value)
            parser.reset()
            partial("做个方块，然后再$value", "做个方块")
            finish("做个方块，然后$value", value)
        }
    }

    @Test fun finalOnlyAndMultiBoundaryHypotheses() {
        finish("创建红色方块然后再放一个球再把它改成绿色", "创建红色方块", "放一个球", "把它改成绿色")
        parser.reset()
        partial("光标，帮我放个三角然后接着再来个圆柱然后放大再创", "帮我放个三角", "来个圆柱", "放大")
        finish("帮我放个三角然后来个圆柱然后放大再创建一个白方块", "创建一个白方块")
        parser.reset()
        partial("创建一个红方块然后", "创建一个红方块")
        finish("创建一个红方块")
        parser.reset()
        finish("在这里画一个球", "在这里画一个球")
    }

    @Test fun locativeAgainIsNotAClauseBoundary() {
        partial("在它上面再放")
        partial("在它上面再放个小方块然后", "在它上面再放个小方块")
        partial("在它上面再放个小方块然后把它移动到左边再帮", "把它移动到左边")
        finish("在它上面再放个小方块然后把它移动到左边再帮我做个球", "帮我做个球")
    }
}
