package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class AirCommandsTest {
    private val origin = Pt(.2f,.1f,-.38f)
    private val forward = Pt(0f,0f,-1f)
    private val default = Aim(Pt(0f,0f,-1.25f))

    @Test fun inAirAndOutOfRange() {
        assertEquals(Aim(Pt(.2f,.1f,-1.25f)), resolveAim(origin, forward, emptyList()))
        assertNotNull(resolveAim(origin,Pt(0f,1f,0f),emptyList()))
        assertNull(resolveAim(origin,Pt(Float.NaN,0f,-1f),emptyList()))
        assertNotNull(resolveAim(origin,Pt(.94f,0f,-.32f),emptyList()))
        assertNull(resolveAim(origin,Pt(0f,0f,0f),emptyList()))
    }

    @Test fun nearestShapeWinsRegardlessOfOrder() {
        val far=Item(1,Kind.BOX,Pt(.2f,0f,-1.4f),.2f,0xffffff)
        val near=far.copy(id=2,pos=Pt(.2f,0f,-.92f))
        val offAxis=far.copy(id=3,pos=Pt(-.15f,0f,-.56f))
        for(objects in listOf(listOf(far,near,offAxis),listOf(offAxis,near,far))) {
            assertEquals(Aim(near.pos,2),resolveAim(origin,forward,objects))
        }
    }

    @Test fun eachHereKeepsItsOwnPointAsHandMoves() {
        val r=References()
        val left=Aim(Pt(-.32f,.22f,-1.25f),1)
        val right=Aim(Pt(.42f,.33f,-1.25f),2)
        r.sample(left,100L)
        r.begin()
        r.observe("在这里",default,300L)
        r.sample(right,500L)
        r.observe("在这里放方块然后在那里放球",default,600L)
        assertEquals(left,r.take("在这里放方块",default,700L))
        assertEquals(right,r.take("在那里放球",default,2300L))
        r.begin()
        assertEquals(default,r.take("在这里放球",default,2500L))
    }

    @Test fun embeddedOrSystemBrowser() {
        for (s in listOf("在这里放个页面","在这里打开一个网页","开一个网页","在这儿打开浏览器")) {
            assertEquals(s,WebCommand(PageAction.OPEN),webCommand(s))
        }
        assertEquals(PageAction.MOVE,webCommand("把网页移到这里")?.action)
        assertEquals(PageAction.EXTERNAL,webCommand("打开系统浏览器")?.action)
        assertEquals("https://www.baidu.com/s?wd=%E7%81%AB%E6%98%9F",webCommand("帮我搜索火星")?.url)
        assertEquals("https://search.bilibili.com/all?keyword=%E7%81%AB%E5%B1%B1",webCommand("我想看火山的视频")?.url)
    }

    @Test fun onlyExplicitBrowserOrSystemCommands() {
        for(s in listOf("不要搜索火星","别打开浏览器","打开javascript:alert(1)","打开https://example.org","播放星空视频","在这里放个球","打开"+"一个".repeat(60)+"未知网站")){
            assertNull(s,webCommand(s))
        }
        assertEquals(SystemTarget.HOME,systemCommand("返回系统桌面"))
        assertEquals(SystemTarget.SETTINGS,systemCommand("打开系统设置"))
        assertNull(systemCommand("我不想打开系统设置"))
        assertNull(systemCommand("打开设置然后返回系统桌面"))
    }
}
