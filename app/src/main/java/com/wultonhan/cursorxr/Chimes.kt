package com.wultonhan.cursorxr

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

internal enum class Cue(val sound:Int) {
    TAP_LOW(R.raw.cx_touch0), TAP_MID(R.raw.cx_touch1), TAP_HIGH(R.raw.cx_touch2),
    BUILD(R.raw.cx_build), RELEASE(R.raw.cx_release), START(R.raw.cx_start),
    LAUNCH(R.raw.cx_jet), PAINT(R.raw.cx_paint),
    C(R.raw.cx_note1), D(R.raw.cx_note2), E(R.raw.cx_note3), G(R.raw.cx_note4), A(R.raw.cx_note5)
}

/** Non-verbal feedback. Follow the user's media volume. Never request exclusive focus. */
internal class Chimes(app:Context):AutoCloseable {
    private val prefs=app.getSharedPreferences("cursorFeel",Context.MODE_PRIVATE)
    var enabled by mutableStateOf(prefs.getBoolean("chimes",true))
        private set
    private val samples=mutableMapOf<Cue,Int>()
    private val pool=runCatching {
        SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()).build()
    }.getOrNull()
    init {
        pool?.let{ p -> Cue.entries.forEach{ cue->
            runCatching { samples[cue]=p.load(app,cue.sound,1) }
        } }
    }
    fun allow(on:Boolean){
        enabled=on
        prefs.edit { putBoolean("chimes",on) }
        if(on)play(Cue.START) else pause()
    }
    private val pitches=listOf(Cue.C,Cue.D,Cue.E,Cue.G,Cue.A)
    fun note(pitch:Int,column:Int){
        pitches.getOrNull(pitch-1)?.let { sound(it,(column-3.5f)/6f,.42f) }
    }
    fun play(cue:Cue,pan:Float=0f) {
        if(!enabled)return
        sound(cue,pan,if(cue==Cue.LAUNCH) .46f else .33f)
    }
    private fun sound(cue:Cue,pan:Float,gain:Float) {
        val id=samples[cue] ?:return
        val x=pan.coerceIn(-1f,1f)
        val left=gain*(1f-.42f*x.coerceAtLeast(0f))
        val right=gain*(1f+.42f*x.coerceAtMost(0f))
        runCatching { pool?.play(id,left,right,1,0,1f) }
    }
    fun pause(){runCatching { pool?.autoPause() }}
    override fun close(){runCatching {pool?.release()};samples.clear()}
}
