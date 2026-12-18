package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class MusicTest {
    private val sample="""{"op":"melody","notes":[1,2,3,0,4,5,3,1],"bpm":118}"""
    private val line="帮我编一段轻快的旋律"
    private fun decode(json:String,text:String=line)=Plan.decode(text,json,setOf(1,2))

    @Test fun restsAndPreviewOnlyReplaceOneCell(){
        val old=Melody.stars
        val n=old.toggle(0,1)
        assertEquals(listOf(0,3,4,5,4,3,2,0),n.notes)
        assertEquals(1,old.notes.first())
        assertEquals(4,n.toggle(7,4).notes.last())
        assertEquals(5,n.toggle(7,4).toggle(7,5).notes.last())
        assertEquals(60,n.faster(Int.MIN_VALUE).bpm)
        assertEquals(180,n.faster(Int.MAX_VALUE).bpm)
        assertEquals(250.0,old.copy(bpm=120).period,.0001)
        assertTrue(n.copy(notes=List(8){0}).empty)
        for((i,p) in listOf(-1 to 2,0 to 6,8 to 3,2 to 0))
            assertTrue(runCatching{old.toggle(i,p)}.isFailure)
    }

    @Test fun explicitSpeechDoesNotHijackOtherPlayback(){
        assertEquals(MusicCommand.OPEN,musicCommand("打开音乐盒",false))
        assertEquals(MusicCommand.PLAY,musicCommand("播放旋律",false))
        assertEquals(MusicCommand.CLOSE,musicCommand(spokenIntent("关闭音乐河"),true))
        assertEquals(MusicCommand.OPEN,musicCommand(spokenIntent("打开音乐"),false))
        assertEquals(MusicCommand.PAUSE,musicCommand("停止音乐",true))
        assertEquals(MusicCommand.FASTER,musicCommand("节奏快一点",true))
        assertEquals(MusicCommand.SLOWER,musicCommand("再慢一点",true))
        assertEquals(MusicCommand.PAUSE,musicCommand("暂停",true))
        for(c in listOf("快一点","暂停","继续播放","放慢一点","播放星空视频","播放","来一段音乐"))
            assertNull(c,musicCommand(c,false))
        for(c in listOf("打开网页","暂停视频","怎么打开音乐盒","不要打开音乐盒","帮我搜索音乐盒","关闭网页")){
            assertNull(c,musicCommand(c,true))
            assertEquals(c,spokenIntent(c))
        }
    }

    @Test fun aNewBarIsOneBoundedActionAndOnlyOpenNotesEnterTheSnapshot(){
        val batch=decode("""{"steps":[$sample],"more":false}""")
        assertEquals(1,batch.count)
        assertTrue(batch.actions.isEmpty())
        assertNull(batch.web)
        assertEquals(Melody(listOf(1,2,3,0,4,5,3,1),118),batch.melody)
        val aim=Aim(Pt(.1f,-.1f,-1f))
        val task=Task(line,aim,aim)
        val scene=Scene()
        assertFalse(spatialSnapshot(aim,scene,0,"","").has("melody"))
        val snapshot=spatialSnapshot(aim,scene,0,"","",batch.melody)
        assertEquals(118,snapshot["melody"].asJsonObject.integer("bpm"))
        assertEquals("[1,2,3,0,4,5,3,1]",snapshot["melody"].asJsonObject["notes"].toString())
        assertTrue(task.accept(batch))
        assertFalse(task.accept(batch))
        task.record(batch,Receipt(true,"已写入音乐盒"))
        val data=task.next(snapshot,Memory().recent(0))
        assertEquals(5,data.integer("remaining"))
        assertEquals("写入音乐盒",data["done"].asJsonArray.single().asJsonObject.string("action"))
    }

    @Test fun noArbitraryPayloadOrAutoPlay(){
        val array="[1,2,3,0,4,5,3,1]"
        val bad=mutableListOf(sample.replace("118","181"),sample.replace("118","59"),sample.replace("118","118.4"),
            sample.replace("118",""" "118" """),sample.dropLast(1)+""","play":true}""",
            sample.dropLast(1)+""","ref":2}""",sample+","+sample,sample+""",{"op":"grow"}""")
        for(n in listOf("[0,0,0,0,0,0,0,0]","[1,2,3]","[1,2,3,0,4,5,3,1,1]",
            "[1,2,3,0,4,6,3,1]","[-1,2,3,0,4,5,3,1]","[1,2,3,0,4,5,3,1.1]","""["1",2,3,0,4,5,3,1]"""))
            bad.add(sample.replace(array,n))
        for(t in bad)assertTrue(t,runCatching{decode("""{"steps":[$t]}""")}.isFailure)
        assertTrue(runCatching{decode("""{"steps":[$sample],"more":true}""")}.isFailure)
        assertTrue(runCatching{decode("""{"steps":[{"op":"activate","ref":1}]}""")}.isFailure)
        for(text in listOf("搜索旋律","怎么编曲","帮我写个音乐盒的故事","不要编一段旋律","写曲子吗","编曲然后打开网页","建一座风车","打开音乐盒","帮我写出旋律的代码"))
            assertTrue(text,runCatching{decode("""{"steps":[$sample]}""",text)}.isFailure)
        for(text in listOf(line,"给我写一段旋律","请帮我创作一首舒缓的曲子","在音乐盒里写一段旋律","把这段旋律改得慢一点"))
            assertTrue(text,compositionRequest(text))
    }
}
