package com.wultonhan.cursorxr

import java.net.URLEncoder

internal data class ModelPlan(val commands:String, val reply:String, val web:WebCommand?)

/** Interpret validated tool data only. Never re-parse model prose or search terms as commands. */
internal object ModelTools {
    private const val SHAPE = "(?:方块|球|三角形|圆柱|房子|光标|花瓶|火箭|风车)"
    private const val COLOR = "[红蓝绿黄橙紫白青粉黑金]色"
    private const val REF = "(?:它|视频|(?:$COLOR)?$SHAPE)"
    private const val PLACE = "(?:在${REF}[左右上下前后]面)?"
    private val command = Regex(
        "${PLACE}创建(?:$COLOR)?$SHAPE(?:(?:[7-9]|[1-3][0-9]|4[0-2])厘米)?|" +
            "${PLACE}播放(?:海边|星空)视频|暂停播放|继续播放|启动它|停掉它|" +
            "(?:选择|复制)$REF|把${REF}(?:改成$COLOR|变成$SHAPE|放大|缩小|" +
            "向[左右上下前后]移动(?:[1-9]|[1-8][0-9]|90)厘米|向[左右]旋转(?:[1-9]|[1-9][0-9]|[12][0-9]{2}|3[0-5][0-9]|360)度|移到这里)"
    )
    private val sites=mapOf(
        "baidu" to Pair(Regex("百度"),"https://www.baidu.com/"),
        "bing" to Pair(Regex("必应|bing"),"https://cn.bing.com/"),
        "bilibili" to Pair(Regex("哔哩哔哩|b站|哔站|比站|小破站|bilibili"),"https://www.bilibili.com/"),
        "wikipedia" to Pair(Regex("维基百科|wikipedia"),"https://zh.wikipedia.org/"),
        "pico" to Pair(Regex("pico|匹克|皮克|披扣|皮扣|皮口"),"https://www.picoxr.com/cn/"),
        "local" to Pair(Regex("网页|页面|浏览器"),"")
    )
    private val searches=mapOf("baidu" to "https://www.baidu.com/s?wd=",
        "bing" to "https://cn.bing.com/search?q=",
        "bilibili" to "https://search.bilibili.com/all?keyword=")
    private val queryWords=Regex("[\u3400-\u4dbf\u4e00-\u9fffA-Za-z0-9 ]{1,40}")
    private val searchIntent=Regex("搜|查找|查一查|查一下|帮我查|给我查|帮我找|给我找|找一下|我想找")
    private val videoIntent=Regex("(?:看|放|找).*视频")
    private val openIntent=Regex("打开|开启|进入|访问|看看|看一下|我想看|我要看|新建|创建|显示|添加|放|来|^开")
    private val combined=Regex("(?:建|搭|画|改|移|放|播放|做|造|加|复制|摆|转).+?(?:然后|接着|再|[，,。])")
    private val negative=Regex("不查|不看|不联网|不访问|不打开|不创建")
    private val punctuation=Regex("[，。！？、,!?\\s]")

    fun validate(text:String,commands:String,reply:String,site:String?,query:String?):ModelPlan {
        require((site==null)==(query==null))
        if(reply.isNotEmpty()){
            require(reply.isNotBlank() && commands.isEmpty() && site==null)
            require(reply.codePointCount(0,reply.length)<=60 && reply.none{it.isISOControl()})
            return ModelPlan("",reply,null)
        }
        val t=punctuation.replace(text,"").lowercase()
        require(t.isNotEmpty() && !refusal.containsMatchIn(t) && !negatives.containsMatchIn(t) && !negative.containsMatchIn(t))
        val steps=if(commands.isEmpty())emptyList() else commands.split('，')
        val count=steps.size+if(site==null)0 else 1
        require(count in 1..6 && commands.length<=200 && steps.all(command::matches))
        val intent=searchIntent.find(text)
        if(steps.isNotEmpty() && (intent!=null || site!=null)){
            val prefix=text.take(intent?.range?.first ?: text.length)
            require(site!=null && combined.containsMatchIn(prefix))
        }
        val web=site?.let{
            val definition=requireNotNull(sites[it])
            val q=requireNotNull(query)
            val url=if(q.isEmpty()){
                require(openIntent.containsMatchIn(t) && definition.first.containsMatchIn(t))
                definition.second.ifEmpty{null}
            }else{
                require(q==q.trim() && queryWords.matches(q) && text.contains(q))
                require(searchIntent.containsMatchIn(t) || it=="bilibili" && videoIntent.containsMatchIn(t))
                requireNotNull(searches[it])+URLEncoder.encode(q,"UTF-8")
            }
            WebCommand(PageAction.OPEN,url)
        }
        return ModelPlan(commands,"",web)
    }
}
