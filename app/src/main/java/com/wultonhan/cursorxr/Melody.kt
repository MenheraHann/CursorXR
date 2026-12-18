package com.wultonhan.cursorxr

/** A bar of eighth notes. 0 is a rest, 1..5 are C D E G A. */
internal data class Melody(val notes:List<Int>,val bpm:Int) {
    init {
        require(notes.size==8 && notes.all{it in 0..5})
        require(bpm in 60..180)
    }
    val period get()=30_000.0/bpm
    val empty get()=notes.all{it==0}
    fun toggle(column:Int,pitch:Int):Melody {
        require(column in notes.indices && pitch in 1..5)
        return copy(notes=notes.mapIndexed{i,n->if(i!=column)n else if(n==pitch)0 else pitch})
    }
    fun faster(delta:Int)=copy(bpm=(bpm.toLong()+delta).coerceIn(60L,180L).toInt())
    companion object {
        val stars=Melody(listOf(1,3,4,5,4,3,2,0),108)
        val waves=Melody(listOf(1,2,3,0,5,4,3,2),88)
    }
}

/** Never interpret a search, cancellation, question or an ordered sequence of other
 * tasks as permission to replace an existing bar. */
private const val MUSIC_NOUN="(?:旋律|曲子|曲调|音乐(?!盒)|曲|节奏)"
private val writeBar=Regex("^(?:写|作|编|做|谱|创作|生成|设计|改编|修改|换|改).{0,22}$MUSIC_NOUN$")
private val editBar=Regex("^(?:把|将).{0,12}$MUSIC_NOUN(?:改成|改为|变得|变成|换成|做成|写成|改得|调得).{1,12}$")
internal fun compositionRequest(text:String):Boolean {
    val line=withoutAddress(text).trim().trimEnd('。','！','吧','呀').replace(" ","")
    if(negatives.containsMatchIn(line) || refusal.containsMatchIn(line) ||
        Regex("不|搜|查|找|网页|视频|什么|怎么|能否|如何|吗|[？?，,]|然后|接着|再把|介绍|教程|故事|代码|清空|删除|设置").containsMatchIn(line))return false
    val request=line.replaceFirst(Regex("^(?:请|帮我|给我|来|我想|我要|用音乐盒|在音乐盒里)*"),"")
    return writeBar.matches(request) || editBar.matches(request)
}

internal enum class MusicCommand { OPEN, CLOSE, PLAY, PAUSE, FASTER, SLOWER, STARS, WAVES }
internal fun musicCommand(raw:String,visible:Boolean):MusicCommand? {
    val text=withoutAddress(raw).trimEnd('。','吧','呀').removePrefix("请")
        .removePrefix("帮我").removePrefix("给我").replace("八拍音乐盒","音乐盒")
    return when(text){
        "音乐盒","打开音乐盒","打开一个音乐盒","开启音乐盒","显示音乐盒","调出音乐盒","我要编曲"->MusicCommand.OPEN
        "关闭音乐盒","关掉音乐盒","收起音乐盒"->MusicCommand.CLOSE
        "播放音乐盒","播放旋律","播放这段旋律","播放这首曲子","播放音乐","开始播放音乐","播放曲子"->MusicCommand.PLAY
        "停止音乐盒","暂停音乐盒","暂停旋律","停止旋律","暂停音乐","停止音乐","关闭音乐","停止播放音乐"->MusicCommand.PAUSE
        else->if(!visible)null else when(text) {
            "听一下","试听","播放一下","开始演奏","开始播放","继续播放","播放"->MusicCommand.PLAY
            "停止播放","暂停播放","暂停","停一下","停下来"->MusicCommand.PAUSE
            "快点","快一点","再快一点","加速","节奏快一点"->MusicCommand.FASTER
            "慢点","慢一点","再慢一点","减速","节奏慢一点"->MusicCommand.SLOWER
            "换成星光","星光旋律"->MusicCommand.STARS
            "换成涟漪","涟漪旋律"->MusicCommand.WAVES
            else->null
        }
    }
}
