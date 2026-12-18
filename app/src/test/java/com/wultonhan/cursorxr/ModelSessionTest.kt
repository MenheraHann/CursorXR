package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class ModelSessionTest {
    @Test fun stopNeverBecomesANewPaidRequest() {
        for(text in listOf("停","停下","停止","停一下","暂停视频")) assertTrue(localSceneControl(text))
    }

    @Test fun onePlanForTheCorrectedUtterance() {
        val speech=Utterance()
        val first="做个蓝色方块然后"
        val corrected="做个绿色方块然后在它上面放个白球"
        assertTrue(speech.feed(first,false,true).isEmpty())
        assertTrue(speech.feed(corrected,false,true).isEmpty())
        assertEquals(listOf(corrected),speech.feed(corrected,true,true))
        assertTrue(speech.feed(corrected,true,true).isEmpty())
        speech.reset()
        assertEquals(listOf("做个蓝色方块"),speech.feed(first,false,false))
    }

    @Test fun safetyAndUndoStayLocalWhileCompoundInstructionsRemainIntact() {
        for(text in listOf("清空","撤销","删掉那个球","关闭视频","暂停播放"))assertTrue(localSceneControl(text))
        for(text in listOf("给我找一个音乐视频","继续在旁边搭个房子","在我指的地方放一个页面","为什么天是蓝的"))assertFalse(localSceneControl(text))
    }
}
