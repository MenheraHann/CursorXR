package com.wultonhan.cursorxr

private val simpleEdit = Regex("^(?:请|帮我|给我|麻烦你)*(?:把|将)?(?:这个|那个|我指的|我指着的|指着的)([红蓝绿黄橙紫白青粉黑金灰]?)色?(方块|球|三角形|圆柱|房子|光标|花瓶|火箭|风车)?(?:改成|改为|变成|换成|涂成|刷成|移到|移动|往|向|挪|旋转|放大|缩小)")
private val namedEdit = Regex("^(?:请|帮我|给我|麻烦你)*(?:把|将)?([红蓝绿黄橙紫白青粉黑金灰]?)色?(方块|球|三角形|圆柱|房子|光标|花瓶|火箭|风车)(?:改成|改为|变成|换成|涂成|刷成|移到|移动|往|向|挪|旋转|放大|缩小)")
private val directedStudio=Regex("(?:这个|那个|我指的|指着的)([红蓝绿黄橙紫白青粉黑金灰]?)色?(花瓶|火箭|风车|方块|球|三角形|圆柱|房子|光标)?")

/** A bare noun that matches several live items has no stable identity. */
internal fun clarifyTarget(text:String,items:List<Item>):String? {
    if (items.size<2)return null
    val hit = namedEdit.find(text) ?: return null
    val color=hit.groupValues[1]
    val noun=hit.groupValues[2]
    val name=if(color.isEmpty())noun else color+"色"+noun
    if(items.count { it.shortName().endsWith(name) }<2)return null
    return "有多个$name，请指向一个说「把这个…」"
}

/** In a direct edit, the user's actual hit is stronger evidence than a generated ref.
 * Reject conflicting references without editing a different object. */
internal fun bindDirectHit(text:String,aim:Aim,batch:Batch,items:List<Item>):Batch? {
    val hit=aim.hit ?: return batch
    if (batch.actions.size!=1)return batch
    val step=batch.actions.single()
    val match=when{
        step.profile!=null && step.command=="选择它" || step.command in setOf("启动它","停掉它") ->
            directedStudio.find(text)
        step.command.startsWith("把它")->simpleEdit.find(text)
        else->null
    } ?: return batch
    val target=items.firstOrNull { it.id==hit }?.shortName() ?: return null
    if(!target.startsWith(match.groupValues[1]) || !target.endsWith(match.groupValues[2]))return null
    if(step.id!=null && step.id!=hit)return null
    return batch.copy(actions=listOf(step.copy(id=hit)))
}
