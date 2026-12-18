package com.wultonhan.cursorxr

import android.os.Handler
import android.os.Looper
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.VideoPlayerComponent
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.ecs.video.*

internal class Film(private val desk:Desk, private val node: Entity, private val id:Int, private val key:String) : CypressMediaPlayerCallback {
    fun matches(item: Item) = item.id == id && item.kind == Kind.VIDEO && item.clip == key
    private val player=CypressMediaPlayer()
    private val texture=VideoMaterial(BlendingMode.OPAQUE,VideoDimensionMode.MONO,MaterialCullingMode.BACK)
    private val panel=MeshResource.createVideoPanel(1f,9f/16f,.017f)
    private val main=Handler(Looper.getMainLooper())
    private var ready=false
    private var started=false
    private var closed=false
    private var target=false
    private var active=true
    private var playing=false

    fun open() {
        desk.mediaStatus(this,"准备中")
        try {
            player.registerCypressMediaPlayerCallback(this)
            desk.app.assets.openFd(if(key=="space") "space.mp4" else "sea.mp4").use {
                check(player.setDataSource(it))
            }
            val component=VideoPlayerComponent(player,panel,texture)
            node.components.set(component)
            component.setDisplayMode(DisplayMode.MONO)
            check(player.prepareAsync())
        } catch(e:Exception){ fail(e) }
    }
    fun state(want:Boolean,inForeground:Boolean) {
        active=inForeground
        target=want
        applyState()
    }
    private fun applyState() {
        if (closed || !ready || playing==(active&&target)) return
        if (active&&target) {
            playing=if(started)player.resume() || player.play() else player.play()
            started=playing
            if (!playing) fail(IllegalStateException("No playback"))
        } else {
            player.pause()
            playing=false
        }
    }
    private fun post(action:()->Unit) {
        main.post { if(!closed) runCatching { action() }.onFailure(::fail) }
    }
    private fun fail(e:Throwable){
        android.util.Log.e("CursorXR","Film error",e)
        desk.message="播放出错，请关闭视频后重试"
        desk.mediaStatus(this,"播放出错")
        close()
    }
    override fun onPrepared()=post {
        player.setLoop(true)
        ready=true
        if (!active || !target) desk.mediaStatus(this,"已暂停")
        applyState()
    }
    override fun onStarted()=post {
        playing=true
        desk.mediaStatus(this,"播放中")
        android.util.Log.i("CursorXR","Film started "+key+" "+player.getVideoWidth()+"x"+player.getVideoHeight())
        applyState()
    }
    override fun onPaused()=post {
        desk.mediaStatus(this,"已暂停")
        android.util.Log.i("CursorXR","Film paused at "+player.getCurrentPosition())
        playing=false
        applyState()
    }
    override fun onCompleted()=post { if(active && target && !player.isPlaying()) {
        player.seekTo(0L); player.play()
    }}
    override fun onVideoSizeChanged(width:Int,height:Int) {}
    override fun onSeekToCompleted() {}
    override fun onStopped() {}
    override fun onError(error:CypressMediaPlayerErrorCode)=post {fail(IllegalStateException(error.toString()))}
    fun close(){
        if(closed)return
        closed=true
        runCatching { player.unregisterCypressMediaPlayerCallback() }
        runCatching { if(ready)player.stop() }
        runCatching { node.components.remove(VideoPlayerComponent::class.java) }
        runCatching { player.close() }
        runCatching { texture.close() }
        runCatching { panel.close() }
    }
}
