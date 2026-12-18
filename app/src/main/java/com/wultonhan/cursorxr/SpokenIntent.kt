package com.wultonhan.cursorxr

private val demonstrative=Regex("这里|那里|这儿|那儿|这个|那个|在[这那]|我指的")
private val previewBlock=Regex("搜索|查询|付款|清空|删除|撤销|设置")
internal fun previewIntent(line:String)=line.length<=200 && demonstrative.containsMatchIn(line) &&
    !negatives.containsMatchIn(line) && !refusal.containsMatchIn(line) && !previewBlock.containsMatchIn(line)

/**
 * A small Mandarin homophone pass for unambiguous spatial phrases. Never rewrite
 * a quoted search, destructive instruction, open-ended question or the caption.
 */
internal fun spokenIntent(raw: String, webActive:Boolean=false): String {
    val line=withoutAddress(raw)
    val compact=line.trimEnd('。','！','!', '吧')
    if(webActive) when(compact) {
        "下一夜","翻到下一夜" -> return "下一页"
        "上一夜" -> return "上一页"
    }
    when (compact) {
        "他看服务状态","她看服务状态" -> return "查看服务状态"
        "他看模型状态","她看模型状态" -> return "查看模型状态"
        "停止寡航" -> return "停止巡航"
        "打开音乐","打开音乐河","打开音乐和" -> return "打开音乐盒"
        "关闭音乐河","关闭音乐和" -> return "关闭音乐盒"
        "打开工座台","打开工做台" -> return "打开工作台"
        "打开互动音响" -> return "打开互动音效"
        "关闭互动音响" -> return "关闭互动音效"
        "创建医美火箭" -> return "创建一枚火箭"
        "来机个长","来击个长" -> return "来击个掌"
        "在我体验" -> return "带我体验"
        "让他转起来","让她转起来" -> return "让它转起来"
    }
    if (line.length > 120 || protected.containsMatchIn(line) || negatives.containsMatchIn(line)) return raw
    return line.replaceFirst(misheardStudio,"打开建模")
        .replaceFirst(misheardPalm,"过来击掌")
        .replaceFirst(misheardVase,"瓶身")
        .replaceFirst(misheardMill,"建一座")
        .replaceFirst(misheardBa,"把")
        .replaceFirst(misheardHouse,"搭一座")
        .replaceFirst(misheardAt,"在")
        .replace(misheardBox,"方块")
        .replace(thingPronoun,"它")
        .replace(misheardTen,"十")
}
private val misheardStudio=Regex("^[大打那]开建[模磨](?=(?:工作台|面板|台|界面)[。！!吧]?$)")
private val misheardPalm=Regex("^过来[击机]掌(?=[。！!吧]?$)")
private val misheardVase=Regex("^平身(?=(?:胖|瘦|宽|细|鼓)一点[。！!吧]?$)")
private val misheardMill=Regex("^建一作(?=小?风车[。！!吧]?$)")
private val protected=Regex("搜|找|查询|网址|网页|问|为什么|是谁|什么|哪|[“”「」《》？?]|清空|删除|撤销")
private val misheardBa=Regex("^马(?=刚才(?:那个|这个)?(?:方块|球|圆柱|房子|三角形).{0,4}(?:变成|改成|移|放大|缩小))")
private val misheardHouse=Regex("搭一做(?=小?房子[。！!吧]?$)")
private val misheardAt=Regex("^再(?=(?:方块|球|房子|圆柱|三角形|它|他)[左右上下前后](?:边|面|侧|方))")
private val misheardBox=Regex("^方款(?=[左右上下前后](?:边|面|侧|方)(?:播放|放|加|创建))")
private val thingPronoun=Regex("(?<=[把在给])[他她](?=(?:的?[左右上下前后](?:边|面|侧|方)|变成|改成|[往向][左右前后上下]|移到|放大|缩小))")
private val misheardTen=Regex("(?<=[左右上下前后]移)石(?=厘米$)|(?<=[左右上下前后]移动)石(?=厘米$)")
