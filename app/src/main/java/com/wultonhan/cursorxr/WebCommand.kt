package com.wultonhan.cursorxr

import java.net.URLEncoder

internal enum class PageAction { OPEN, EXTERNAL, CLOSE, SCROLL_UP, SCROLL_DOWN, BACK, GROW, SHRINK, MOVE, HOME, RESULT }
internal data class WebCommand(val action: PageAction, val url: String? = null, val result: Int = 0)
internal data class Page(val url: String?, val position: Pt, val width: Float=.86f, val key:Int=0, val yaw:Float=0f)

internal val refusal=Regex("不要|不能|不许|取消|别|不用|不想|无需|先不|不需要|不准|不播放|请勿|不打开|不搜")
private val location = Regex("在这[里儿]?|在那[里儿]?")
private val openSite = Regex("(?:一张|帮我|给我|我想|请|用|让|到|去|把|先|再|在|来|看|放|开启|开|新建|创建|添加|加|显示|打开|一下|一个|个|系统|自带|外部|浏览器|的|网页|页面|网站|首页|主页|百度|必应|哔哩哔哩|b站|哔站|比站|小破站|维基百科|pico|官网|中国|皮克|披扣|皮扣|皮口|匹克|了|吧)+")
private val search=Regex("^(?:(?:帮我|给我|请|我想|在|去|上|到|用|网页|浏览器|系统|外部|自带|百度|必应|哔哩哔哩|哔站|比站|b站|小破站|里|打开|再|先))*(?:搜索一下|搜索|查找|搜一下|搜一搜|搜搜|搜)(.{1,80})$")
private val bili=Regex("哔哩哔哩|b站|哔站|比站|小破站")

/** No arbitrary URL, Intent, script, or package can come from a transcript or model. */
internal fun webCommand(text:String):WebCommand? {
    val raw=withoutAddress(text).lowercase().replace(Regex("[，。！？、,!?\\s]"),"")
    if(raw.length>140 || refusal.containsMatchIn(raw))return null
    val t=location.replaceFirst(raw,"").replace("网业","网页").replace("网叶","网页")
    val compact=t.removePrefix("请").removePrefix("帮我").removePrefix("把").replace("这个","")
    val choose=Regex("(?:打开|点开|选择|看看|播放)第([一二三四五六七八九十1-9]|10)(?:个|条)?(?:搜索结果|结果|视频)").matchEntire(compact)
    if(choose!=null){
        val ordinal=choose.groupValues[1]
        return WebCommand(PageAction.RESULT,result=ordinal.toIntOrNull() ?: "一二三四五六七八九十".indexOf(ordinal)+1)
    }
    when(compact){
        "关闭网页","关闭页面","关掉网页","关掉页面","把网页关了","网页关掉","页面关掉","网页关了","收起网页","关网页","关闭浏览器" -> return WebCommand(PageAction.CLOSE)
        "翻到下一页","下一页","网页向下翻","向下翻","往下翻","向下滚动","往下滚","下翻" -> return WebCommand(PageAction.SCROLL_DOWN)
        "上一页","向上翻","网页向上翻","往上翻","向上滚动","往上滚","上翻" -> return WebCommand(PageAction.SCROLL_UP)
        "返回上一页","网页返回","网页后退" -> return WebCommand(PageAction.BACK)
        "网页回到顶部","回到顶部" -> return WebCommand(PageAction.HOME)
        "网页放大","放大网页","页面放大","放大页面" -> return WebCommand(PageAction.GROW)
        "网页缩小","缩小网页","页面缩小","缩小页面" -> return WebCommand(PageAction.SHRINK)
        "页面放到这里","网页放到这里","页面移到这里","网页移到这里","页面移到这","网页移到这","移动网页","移动页面","页面放到这","网页放到这" -> return WebCommand(PageAction.MOVE)
    }
    val external=t.contains("系统浏览器") || t.contains("自带浏览器") || t.contains("外部浏览器")
    val videoQuery=Regex("^(?:请)?(?:帮我找|给我找|帮我搜|我想看|我要看|我想找)(?:一下|一些|一个|一段|个|段)?(?:关于)?(.{1,40}?)的?视频$").matchEntire(t)?.groupValues?.get(1)
    if(videoQuery!=null && !Regex("海边|海景|海洋|大海|海浪|海滩|日落|太空|星空|宇宙|星球|星星|银河|^一?个$|^一?段$|^这个$|^那个$|^一?些$|^刚才").containsMatchIn(videoQuery)){
        return WebCommand(PageAction.OPEN,"https://search.bilibili.com/all?keyword="+URLEncoder.encode(videoQuery,"UTF-8"))
    }
    val q=search.matchEntire(t)?.groupValues?.get(1)
    if(q==null && (!openSite.matches(t) || !Regex("打开|开启|来|放|添加|创建|显示|新建|我想看|帮我看|^开").containsMatchIn(t)))return null
    val prefix=if(q==null)t else t.dropLast(q.length)
    val word=q?.let{URLEncoder.encode(it,"UTF-8")}
    val url=when{
        bili.containsMatchIn(prefix) -> if(word==null)"https://www.bilibili.com/" else "https://search.bilibili.com/all?keyword=$word"
        "必应" in prefix -> if(word==null)"https://cn.bing.com/" else "https://cn.bing.com/search?q=$word"
        word!=null -> "https://www.baidu.com/s?wd=$word"
        "维基百科" in t -> "https://zh.wikipedia.org/"
        "百度" in t -> "https://www.baidu.com/"
        "官网" in t -> "https://www.picoxr.com/cn/"
        external -> "https://www.baidu.com/"
        "网页" in t || "页面" in t || "浏览器" in t -> null // Bundled offline sample
        else -> return null
    }
    return WebCommand(if(external) PageAction.EXTERNAL else PageAction.OPEN,url)
}


internal enum class SystemTarget { HOME, SETTINGS, WIFI }

/** Only exact, deliberate requests can leave the current task. */
internal fun systemCommand(text:String):SystemTarget? = when(withoutAddress(text)
    .removePrefix("请").removePrefix("帮我").removePrefix("请").trimEnd('吧','。')){
    "回到桌面","返回桌面","返回系统桌面","回到系统桌面","回到主屏幕","打开系统桌面"->SystemTarget.HOME
    "打开系统设置","打开设置","进入系统设置"->SystemTarget.SETTINGS
    "打开无线网络设置","打开网络设置","打开无线设置","打开WiFi设置","打开wifi设置"->SystemTarget.WIFI
    else->null
}
