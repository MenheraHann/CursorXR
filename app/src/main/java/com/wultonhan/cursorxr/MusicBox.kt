package com.wultonhan.cursorxr

import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlin.math.*

/** Local, explicit playback. One clock drives the stage cursor, highlighted key and SoundPool. */
internal class MusicBox(private val scope:CoroutineScope,private val chimes:Chimes,
                        private val onEdit:()->Unit,private val onAction:(Lesson)->Unit) {
    var anchor by mutableStateOf<Aim?>(null)
        private set
    val visible get()=anchor!=null
    var song by mutableStateOf(Melody.stars)
        private set
    var step by mutableIntStateOf(-1)
        private set
    var playing by mutableStateOf(false)
        private set
    val station:Pt? get(){
        val a=anchor ?:return null
        // Local units match the 900 dp instrument with 8 x 98 dp columns.
        val x=if(step<0)-.401f else -.331f+.098f*step
        val height=if(step<0).315f else .307f+.004f*song.notes[step]
        return a.point.localOffset(a.yaw,x,height,.014f)
    }
    private var clock:Job?=null
    fun show(look:LookPose?,score:Melody?=null){
        val origin=look?.origin ?:stageOrigin
        val point=ViewAxes.capture(look)?.offset(origin,0f,-1.09f) ?: origin.copy(z=origin.z-1.09f)
        anchor=Aim(point.copy(y=origin.y-.036f),viewer=origin)
        if(score!=null){ pause();song=score }
    }
    fun close(){
        pause()
        anchor=null
    }
    fun select(value:Melody){
        if(!visible)return
        onEdit()
        song=value
        if(song.empty)pause()
    }
    fun note(column:Int,pitch:Int) {
        if(!visible)return
        select(song.toggle(column,pitch))
        onAction(Lesson.COMPOSE)
        if(playing)onAction(Lesson.LISTEN)
        if(!playing) {
            step=column
            chimes.note(song.notes[column],column)
        }
    }
    fun tempo(delta:Int)=select(song.faster(delta))
    fun clear()=select(song.copy(notes=List(8){0}))
    fun pause(){
        playing=false
        clock?.cancel()
        clock=null
        step=-1
    }
    fun play(){
        if(playing || !visible || song.empty)return
        playing=true
        onAction(Lesson.LISTEN)
        clock=scope.launch {
            var deadline=SystemClock.uptimeMillis().toDouble()
            var i=0
            while(isActive && visible && playing) {
                val now=SystemClock.uptimeMillis()
                val period=song.period
                // Skip missed columns after a stall. Never replay a burst of old notes.
                val missed=((now-deadline)/period).toInt().coerceAtLeast(0)
                i=(i+missed)%8
                step=i
                chimes.note(song.notes[i],i)
                i=(i+1)%8
                deadline+=period*(missed+1)
                delay(ceil(deadline-SystemClock.uptimeMillis()).toLong().coerceAtLeast(1L))
            }
        }
    }
}
