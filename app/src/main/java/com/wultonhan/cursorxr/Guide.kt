package com.wultonhan.cursorxr

/** Opt-in practice. Events are produced by successful interactions, never by a timer.
 * The guide owns neither the scene nor the user's selection. */
internal enum class Lesson(val prompt:String) {
    HELLO("伸手轻拍箭头，或对准它点一下"),
    HOLD("长按箭头，打开建模工作台"),
    POT("点工作台上的「花瓶」，做一个陶器"),
    SHAPE("拖动轮廓上的亮点，捏出喜欢的弧度"),
    SPIN("点一下空中的花瓶，让它旋转展示"),
    ROCKET("点工作台上的「火箭」，造一枚火箭"),
    LAUNCH("点一下空中的火箭，发射它"),
    MILL("点工作台上的「风车」，造一座风车"),
    WIND("点一下空中的风车，让风叶转起来"),
    MUSIC("点工作台上方的音符，打开音乐盒"),
    COMPOSE("点空格加音符，再点同一个格子就清除"),
    LISTEN("点「播放」，看看箭头怎么跟着节拍飞");

    fun after(event:Lesson):Lesson {
        if(event==this && this!=LISTEN)return entries[ordinal+1]
        return this
    }
    fun requires(kind:Kind)=when(kind){
        Kind.VASE -> this==POT || this==SHAPE || this==SPIN
        Kind.ROCKET -> this==ROCKET || this==LAUNCH
        Kind.WINDMILL -> this==MILL || this==WIND
        else ->false
    }

    fun hint(item:Item?,empty:Boolean):String=when{
        this==SHAPE && item?.kind!=Kind.VASE ->"先在工作台选中花瓶，再拖动轮廓点"
        this==LISTEN && empty ->"这段旋律还没有声音，先选几个格子"
        else->prompt
    }
}


/**
 * At three steps the user has just pinched a world object and now looks back at the panel.
 * A gaze pinch can still arrive at the old target. Defer that one stop, for this model only.
 * Free play, direct manipulation, speech and the explicit workbench buttons never wait.
 */
internal class GuideFocus {
    private var expected:Lesson?=null
    private var id=-1
    private var since=0L

    fun started(item:Item,from:Lesson?,next:Lesson?,now:Long){
        expected=when(item.kind) {
            Kind.VASE->if(from==Lesson.SPIN)Lesson.ROCKET else null
            Kind.ROCKET->if(from==Lesson.LAUNCH)Lesson.MILL else null
            Kind.WINDMILL->if(from==Lesson.WIND)Lesson.MUSIC else null
            else->null
        }?.takeIf{it==next && item.running}
        id=item.id
        since=now
    }

    fun refocus(item:Item,lesson:Lesson?,gaze:Boolean,now:Long):Boolean {
        val step=expected ?:return false
        expected=null
        return gaze && lesson==step && id==item.id && item.running && now-since in 0L..2500L
    }
}
