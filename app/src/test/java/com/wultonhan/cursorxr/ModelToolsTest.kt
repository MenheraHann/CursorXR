package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class ModelToolsTest {
    private fun plan(text:String,commands:String="",reply:String="",site:String?=null,q:String?=null)=
        ModelTools.validate(text,commands,reply,site,q)

    @Test fun fixedInAppSitesAndEncodedLiteralQueries(){
        val result=plan("先放个球然后在必应搜索太空 飞船","创建球",site="bing",q="太空 飞船")
        assertEquals("创建球",result.commands)
        assertEquals(PageAction.OPEN,result.web?.action)
        assertEquals("https://cn.bing.com/search?q=%E5%A4%AA%E7%A9%BA+%E9%A3%9E%E8%88%B9",result.web?.url)
        assertEquals("https://www.bilibili.com/",plan("帮我打开B站",site="bilibili",q="").web?.url)
        assertEquals(PageAction.OPEN,plan("在这里放个网页",site="local",q="").web?.action)
        assertTrue(plan("我想看企鹅的视频",site="bilibili",q="企鹅").web!!.url!!.startsWith("https://search.bilibili.com/"))
    }

    @Test fun repliesAreOnlyText(){
        assertEquals("暂停播放",plan("你能做什么",reply="暂停播放").reply)
        for(line in listOf(""," ","abc\n","好".repeat(61)))assertThrows(IllegalArgumentException::class.java){plan("hi",reply=line)}
        assertThrows(IllegalArgumentException::class.java){plan("帮我开百度","创建球",reply="好的")}
    }

    @Test fun rejectBadSitesSearchAndExtraActions(){
        for((text,site,q) in listOf(Triple("打开百度","https://baidu.com",""),Triple("打开百度","bing",""),
            Triple("搜你好","baidu","敏感信息"),Triple("不要搜索灯","bing","灯"),
            Triple("网页","local",""), Triple("查找海边","local","海边"),Triple("搜a&x","bing","a&x"))){
            assertThrows(IllegalArgumentException::class.java){plan(text,site=site,q=q)}
        }
        assertThrows(IllegalArgumentException::class.java){plan("帮我搜创建球","创建球")}
        assertThrows(IllegalArgumentException::class.java){plan("帮我搜创建球","创建球",site="bing",q="创建球")}
    }

    @Test fun validateEntirePlanBeforeApplying(){
        for(line in listOf("清空","创建球，删除","创建球6厘米","创建球43厘米","把它向右旋转361度","把它向左移动91厘米",
            "打开百度","创建球，暂停播放，创建球，创建球，创建球，创建球，创建球")){
            assertThrows(IllegalArgumentException::class.java){plan("做个雕塑",line)}
        }
        val valid="创建红色方块，在它上面创建白色球，在方块右面播放星空视频"
        val scene=Scene()
        assertFalse(scene.execute(plan("在方块上放个球并播放星空",valid).commands,Pt(0f,0f,-1f)).startsWith("未"))
        assertEquals(listOf(Kind.BOX,Kind.BALL,Kind.VIDEO),scene.items.map{it.kind})
    }
}
