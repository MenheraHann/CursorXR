package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class VideoResultsTest {
    @Test fun leavingTheAppAlwaysRequiresExplicitExternalNavigation(){
        assertEquals(PageAction.OPEN,webCommand("打开浏览器")?.action)
        assertEquals(PageAction.EXTERNAL,webCommand("打开系统浏览器")?.action)
        assertEquals(PageAction.EXTERNAL,webCommand("用外部浏览器打开百度")?.action)
    }
    @Test fun resultSelectionOnlyMatchesExplicitOrdinals(){
        assertEquals(1,webCommand("打开第一个视频")?.result)
        assertEquals(2,webCommand("点开第二条结果")?.result)
        assertEquals(10,webCommand("选择第十个搜索结果")?.result)
        for(t in listOf("不要播放第一个视频","打开第一个方块","打开第十一个视频","选择第二条付款链接","搜索打开第一条结果"))
            assertNotEquals(PageAction.RESULT,webCommand(t)?.action)
    }
    @Test fun internetPageCanOnlyProvideAVideoIdentifier(){
        assertTrue(videoSearch("https://search.bilibili.com/all?keyword=sea"))
        for(bad in listOf("https://search.bilibili.com.evil.org/all","http://search.bilibili.com/all",
            "https://foo@search.bilibili.com/all","https://search.bilibili.com/login","file:///video"))
            assertFalse(videoSearch(bad))
        for(bad in listOf(null,"null","https://www.bilibili.com/video/BV1a12345678","\"BV1a12345678/../login\"","javascript:alert(1)"))
            assertNull(videoResultUrl(bad))
        assertEquals("https://www.bilibili.com/video/BV1a12345678/",videoResultUrl("\"BV1a12345678\""))
        assertTrue(videoResultScript(2).contains("ids.length===2"))
        assertThrows(IllegalArgumentException::class.java){videoResultScript(0)}
    }
}
