package com.wultonhan.cursorxr

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Only opt-in, locally installed Mandarin voices. App sounds never count as user
 * intent. Touching the cursor or saying a short stop phrase interrupts speech.
 */
internal class ReplyVoice(private val app:Context, private val notice:(String)->Unit) : AutoCloseable {
    private val main=Handler(Looper.getMainLooper())
    private var tts:TextToSpeech?=null
    private var generation=0
    private var current:String?=null
    private var started:String?=null
    private var index=0
    private var ready=false
    private var quietUntil=0L
    val playing get() = current!=null
    val suppressInput get() = playing || SystemClock.elapsedRealtime()<quietUntil

    fun enable() {
        if(ready) { notice("语音回复已开启");return }
        if(tts!=null)return
        val epoch=++generation
        notice("正在检查本机中文语音…")
        try {
            tts=TextToSpeech(app) { code ->
                main.post {
                    if(generation!=epoch)return@post
                    val engine=tts
                    if(code!=TextToSpeech.SUCCESS || engine==null || !configure(engine)) {
                        unavailable()
                    } else {
                        ready=true
                        notice("语音回复已开启 · 播报时说「停」或点按光标可打断")
                    }
                }
            }
            main.postDelayed({ if(epoch==generation && !ready) unavailable() },4500L)
        } catch (_: Exception) { unavailable() }
    }
    private fun unavailable() {
        close()
        notice("没有可用的离线中文语音，继续使用字幕")
    }
    private fun configure(engine:TextToSpeech):Boolean = runCatching {
        val candidates=engine.voices.orEmpty().filter {
            it.locale.language==Locale.CHINESE.language && !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country=="CN" }
            .thenByDescending { it.quality })
        val voice=candidates.firstOrNull { engine.setVoice(it)==TextToSpeech.SUCCESS } ?: return false
        if(engine.voice?.name!=voice.name || engine.voice?.isNetworkConnectionRequired!=false)return false
        engine.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
            override fun onStart(id:String?) {
                main.post { if(id!=null && current==id)started=id }
            }
            override fun onDone(id:String?) = end(id,false)
            @Deprecated("Legacy callback")
            override fun onError(id:String?) = end(id,true)
            override fun onError(id:String?,errorCode:Int) = end(id,true)
            override fun onStop(id:String?,interrupted:Boolean) = end(id,false)
            private fun end(id:String?,failed:Boolean) {
                main.post {
                    if(id==null || current!=id)return@post
                    finish()
                    if(failed)unavailable()
                }
            }
        })==TextToSpeech.SUCCESS
    }.getOrDefault(false)

    fun speak(text:String) {
        val engine=tts ?: return
        if(!ready || text.isBlank())return
        val ticket="cxr-"+(++index)
        current=ticket
        if(!runCatching {
            engine.voice?.isNetworkConnectionRequired==false &&
                engine.speak(text.take(60),TextToSpeech.QUEUE_FLUSH,null,ticket)==TextToSpeech.SUCCESS
        }.getOrDefault(false)) {
            unavailable()
            return
        }
        // Some PICO firmwares accept the synth request but provide no callbacks.
        // Never silence recognition for a full reply if speech didn't even start.
        main.postDelayed({ if(current==ticket && started!=ticket)unavailable() },2_500L)
        main.postDelayed({ if(current==ticket) unavailable() },20_000L)
    }
    private fun finish(){
        if(current!=null)quietUntil=SystemClock.elapsedRealtime()+500
        current=null
        started=null
    }
    fun stop() {
        if(playing) {
            finish()
            runCatching { tts?.stop() }
        }
    }
    override fun close() {
        generation++
        ready=false
        stop()
        runCatching { tts?.shutdown() }
        tts=null
    }
}
