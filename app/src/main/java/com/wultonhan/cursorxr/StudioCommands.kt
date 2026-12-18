package com.wultonhan.cursorxr

/** The optional panel stays local. Match complete requests so that questions,
 * searches about a UI and model settings keep their own routes. */
internal enum class StudioCommand { OPEN, CLOSE, GREET, RETURN, TOUR, EXIT_TOUR, MUTE_EFFECTS, ENABLE_EFFECTS }
private const val STUDIO="(?:空间)?(?:建模工作台|造型工作台|建模工具|建模界面|建模面板|工具面板|控制面板|创作面板|建模台|操作台|工作台|工具箱|面板|界面|ui)"
private val openStudio=Regex("(?:(?:打开|开启|展开|显示|调出|叫出|弹出|放|来|新建|创建|给我)(?:一?个)?$STUDIO|建模|我要建模|我想建模|建个模|建一个模|开始建模|打开建模|进入建模|工作台)")
private val closeStudio=Regex("(?:(?:关闭|关掉|收起来|收起|隐藏|退出|关上)(?:这个)?(?:$STUDIO|建模)|把${STUDIO}(?:收起来|关掉|关了))")
internal fun studioCommand(raw:String):StudioCommand? {
    val line=withoutAddress(raw).lowercase().trimEnd('吧','啊','呀','。','！').replace(" ","")
        .removePrefix("请").removePrefix("帮我").removePrefix("给我").removePrefix("在这里")
    return when {
        line in setOf("开始演示","打开演示","带我体验","带我玩","开始体验","打开新手引导","开始新手引导")->StudioCommand.TOUR
        line in setOf("结束演示","停止演示","退出演示","关闭演示","退出引导","关闭引导")->StudioCommand.EXIT_TOUR
        openStudio.matches(line)->StudioCommand.OPEN
        closeStudio.matches(line)->StudioCommand.CLOSE
        line in setOf("过来","过来一下","靠近我","来我这里","来击掌","击掌","来击个掌","击个掌","过来击掌","飞过来","到我手边","过来玩","来我手边")->StudioCommand.GREET
        line in setOf("回去","回到中间","回来","飞回去","离远一点")->StudioCommand.RETURN
        line in setOf("关掉音效","关闭音效","关闭互动音效")->StudioCommand.MUTE_EFFECTS
        line in setOf("打开音效","开启音效","打开互动音效")->StudioCommand.ENABLE_EFFECTS
        else->null
    }
}

internal val Kind.interactive get()=this==Kind.ROCKET || this==Kind.WINDMILL || this==Kind.VASE
internal val Kind.label get()=when(this){
    Kind.BOX->"方块";Kind.TRIANGLE->"三角形";Kind.BALL->"球";Kind.CYLINDER->"圆柱"
    Kind.HOUSE->"房子";Kind.CURSOR->"光标";Kind.VIDEO->"视频"
    Kind.VASE->"花瓶";Kind.ROCKET->"火箭";Kind.WINDMILL->"风车"
}
internal val Item.actionLabel get()=when(kind) {
    Kind.ROCKET->if(running)"降落" else "发射"
    Kind.WINDMILL->if(running)"停止转动" else "启动风车"
    Kind.VASE->if(running)"停止展示" else "旋转展示"
    Kind.VIDEO->if(playing)"暂停" else "继续播放"
    else->"转动 45°"
}

internal data class Switch(val kind:Kind?, val on:Boolean)
internal fun directed(text:String)=text.contains("这个") || text.contains("那个") ||
    text.contains("我指的") || text.contains("指着的")
internal fun mechanism(line:String):Switch? {
    val s=line.removePrefix("请").removePrefix("帮我").removePrefix("把").removePrefix("让")
        .removeSuffix("吧").replace(Regex("(?:这个|那个|我指的|我指着的|指着的)(?=火箭|花瓶|风车)"),"")
    return when(s) {
        "发射","点火","起飞","发射火箭","火箭发射","启动火箭","火箭起飞","火箭升空","火箭点火","火箭飞起来","发射它"->Switch(Kind.ROCKET,true)
        "降落","着陆","火箭降落","降落火箭","收回火箭","火箭着陆","火箭飞回来","火箭落下来","火箭回来","落地","停止火箭"->Switch(Kind.ROCKET,false)
        "启动风车","开动风车","打开风车","风车转起来","风车转动","风车启动","转动风车","风车开始转动"->Switch(Kind.WINDMILL,true)
        "关掉风车","停下风车","停止风车","关闭风车","风车停下","风车停下来","风车停止转动","暂停风车"->Switch(Kind.WINDMILL,false)
        "旋转展示","花瓶转起来","花瓶开始旋转","转动花瓶","展示花瓶","开始展示"->Switch(Kind.VASE,true)
        "停止展示","花瓶停下来","停止旋转","停止转动花瓶","花瓶停止旋转"->Switch(Kind.VASE,false)
        "启动它","它动起来","它转起来","转起来","开始转动","启动这个","启动模型"->Switch(null,true)
        "停掉它","它停下来","停止转动","停止这个","停止模型"->Switch(null,false)
        else->null
    }
}
internal fun Item.switched(on:Boolean):Item? {
    if(!kind.interactive)return null
    if(on==running)return this
    if(kind!=Kind.ROCKET)return copy(running=on)
    val dy=if(on) (size*1.12f).coerceIn(.13f,.35f) else -lift
    if(pos.y+dy !in -3f..6f)return null
    return copy(pos=pos.copy(y=pos.y+dy),running=on,lift=if(on)dy else 0f)
}

/** Bounded edits match the same six control points used by the lathe. */
private val sculpt=Regex("(?:把|将|给)?(?:这个|那个|它)?(?:花瓶)?的?(瓶口|瓶颈|脖子|颈部|瓶身|瓶肚|肚子|肚|瓶肩|瓶底|底部)(?:改|变|弄|再|调|做|拉|捏|收)?(细|大|小|粗|窄|宽|胖|鼓|瘦|张开|放大|缩小|收紧|收窄|变宽|放宽|加宽)(?:一?点|一些|点儿|一点儿|一点点)?")
internal data class Sculpt(val index:Int,val amount:Int)
internal fun sculpture(line:String):Sculpt? {
    val parts=sculpt.matchEntire(line)?.groupValues ?:return null
    val i=when(parts[1]){
        "瓶口"->5;"瓶颈","颈部","脖子"->4;"瓶肩"->3;"瓶底","底部"->0;else->2
    }
    return Sculpt(i,if(parts[2] in listOf("细","小","窄","瘦","缩小","收紧","收窄")) -14 else 14)
}
