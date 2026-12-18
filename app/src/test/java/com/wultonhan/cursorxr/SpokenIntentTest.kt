package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class SpokenIntentTest {
    @Test fun onlyTreatPageHomophonesAsNavigationWhenThereIsAPage(){
        for (line in listOf("下一夜","上一夜","翻到下一夜")){
            assertEquals(line,spokenIntent(line))
            val expected=if (line.startsWith("上")) PageAction.SCROLL_UP else PageAction.SCROLL_DOWN
            assertEquals(expected,webCommand(spokenIntent(line,true))?.action)
        }
        for (line in listOf("帮我搜索下一夜","不要翻到下一夜","上一夜是什么","搜搭一做小房子")){
            assertEquals(line,spokenIntent(line,true))
        }
        assertEquals("在这里搭一座小房子",spokenIntent("在这里搭一做小房子"))
    }
    @Test fun posterCommandWorksWithoutConnectivity(){
        val scene=Scene()
        val point=Pt(.23f,-.20f,-1.5f)
        assertEquals("已创建房子",scene.execute("在这里搭一座小房子",point))
        assertEquals(point,scene.items.single().pos)
        assertEquals(Kind.HOUSE,scene.items.single().kind)
    }
    @Test fun previewIsPureAndUsesTheSamePointAsTheFinalAction(){
        val r=References()
        val a=Aim(Pt(-.3f,.1f,-1.2f),input="hand")
        val b=Aim(Pt(.3f,.1f,-1.2f),input="hand")
        r.begin();r.sample(a,0);r.observe("在这里",b,10);r.sample(b,100)
        repeat(3) { assertEquals(a,r.preview("在这里放",b,150)) }
        assertEquals(a,r.take("在这里放一个球",b,200))
        assertTrue(previewIntent("在这里放"))
        for(s in listOf("这里不要放","帮我搜索这里的书","删除这个","在这取消","打开设置"))
            assertFalse(previewIntent(s))
    }
    @Test fun homophonesDoNotTurnQuestionsOrSearchIntoEdits(){
        for(raw in listOf("搜索方款右边播放星空","帮我找一下他看模型状态","在他上面是什么",
            "他看服务状态是什么意思","再放个方块","停止寡航是什么意思","不要把他变成蓝色",
            "把他变成蓝色然后删除","把他叫过来","把他当朋友","网页搜索在她右边","打开模型设置")){
            assertEquals(raw,spokenIntent(raw))
        }
    }
    @Test fun statusAndFlightStayOnTheHeadset(){
        assertEquals(ServiceAction.STATUS,serviceAction(spokenIntent("他看服务状态")))
        assertEquals(ServiceAction.LOCAL,serviceAction(spokenIntent("切换本地")))
        val flight=FlightCommands()
        assertTrue(flight.handle(spokenIntent("停止寡航")))
        assertFalse(flight.cruising)
    }
    @Test fun realDecoderSubstitutionsKeepThePlacementAndUnits(){
        val s=Scene()
        val at=Pt(0f,-.11f,-1.2f)
        fun run(text:String) {
            val receipt=s.execute(spokenIntent(text),at)
            assertFalse("$text => $receipt",receipt.startsWith("未"))
        }
        run("在这里放一个红色方块")
        run("在他上面加个蓝色三角形")
        run("马刚才那个方块变成金色")
        assertEquals("金色方块",s.items.first().shortName())
        run("方款右边播放星空视频")
        assertTrue(s.items.last().pos.x>s.items.first().pos.x)
        assertEquals("space",s.items.last().clip)
        run("关闭视频")
        val prev=s.items.last().pos
        run("把他往左移石厘米")
        assertEquals(prev.x-.10f,s.items.last().pos.x,.001f)
    }
}
