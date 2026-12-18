package com.wultonhan.cursorxr

internal data class Placement(val text:String,val surface:String?=null,val useLook:Boolean=false,val specific:Boolean=false)
private val realSurface=Regex("(?:在|到|往)(?:这张|那张|这面|那面|这个|那个|我指的|我的|前面的|眼前的|这|那)?(桌面|桌子|茶几|餐桌|书桌|墙面|墙壁|地板|地面|天花板|沙发|椅子|柜子|窗户|桌|墙|床|地)(?:上面|上边|上)?")
private val looking=Regex("我(?:正在|现在)?(?:看着|看到|注视|盯着|看)的(?:那个|这个)?(?:地方|位置|那里|这里|那儿|点)|视线落点")
private val targeting=Regex("这里|这儿|那里|那儿|在这|在那|我指的|指着的")

/** Preserve search terms and system intents. Only consume location words in placement requests. */
internal fun placement(text:String):Placement {
    if(systemCommand(text)!=null || text.contains("系统桌面") || Regex("搜索|搜一下|帮我搜|查找|我想看").containsMatchIn(text))
        return Placement(text)
    val look=looking.containsMatchIn(text)
    var line=looking.replace(text,"这里")
    val surface=realSurface.find(line)
    if(surface!=null){
        val label=surfaceLabel(surface.groupValues[1])
        val moving=surface.value.contains("到") || line.startsWith("把") && surface.range.first>0
        val start=line.substring(0,surface.range.first).removeSuffix("贴").removeSuffix("挂").removeSuffix("摆").removeSuffix("放")
        line=if(moving) start.removeSuffix("移").removeSuffix("移动")+"移到这里"+line.substring(surface.range.last+1)
            else if(start.isNotBlank() && line.endsWith(surface.value) && start.endsWith("网页"))"在这里放个网页" else line.replaceRange(surface.range,"在这里")
        return Placement(line,label,look,true)
    }
    return Placement(line,useLook=look,specific=look || targeting.containsMatchIn(line))
}

internal fun namedTarget(room:RoomSense,label:String,aim:Aim,look:Aim?):Aim? {
    if(aim.wall?.label==label)return aim
    if(look?.wall?.label==label)return look
    val hit=room.nearest(label,aim.viewer)?:return null
    return Aim(hit.point,wall=hit,input="default",viewer=aim.viewer)
}
