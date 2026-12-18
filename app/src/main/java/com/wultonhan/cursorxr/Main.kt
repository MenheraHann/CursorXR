package com.wultonhan.cursorxr

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.*
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.pico.spatial.ui.platform.LocalSpatialContainerRecenterManager
import com.pico.spatial.ui.platform.SpatialContainerRecenterListener
import java.lang.ref.WeakReference

class MainActivity : SpatialLaunchActivity() {
    private val app get() = application as CursorApp
    private var waiting = false
    private val requested get() = getSharedPreferences("voicePermissions", MODE_PRIVATE)
    override fun onPostResume() {
        super.onPostResume()
        app.host = WeakReference(this)
        onStageReady()
    }
    fun onStageReady() {
        if (!waiting && app.host?.get() === this) app.desk?.resume()
    }
    fun ask(permissions: List<String>, retry: Boolean = false): Boolean {
        if (waiting || app.host?.get() !== this) return waiting
        val missing = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED &&
                (retry || !requested.getBoolean(it, false))
        }
        if (missing.isEmpty()) return false
        val editor = requested.edit()
        missing.forEach { editor.putBoolean(it, true) }
        editor.apply()
        waiting = true
        try { requestPermissions(missing.toTypedArray(), 44) }
        catch (_: RuntimeException) { waiting = false; Log.w("CursorXR","Permission request unavailable") }
        return waiting
    }
    fun retrySensors() {
        if (!ask(listOf(HAND_PERMISSION, ROOM_PERMISSION, EYE_PERMISSION), true)) onStageReady()
    }
    fun retryMic() {
        if (!ask(listOf(Manifest.permission.RECORD_AUDIO), true)) onStageReady()
    }
    override fun onPause(){
        if(app.host?.get()===this){app.host=null;app.desk?.suspendInput()}
        super.onPause()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,grants:IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if(code==44){waiting=false;window.decorView.post{onStageReady()}}
    }
}

class CursorApp : Application() {
    internal var host: WeakReference<MainActivity>? = null
    internal var desk: Desk? = null

    override fun onCreate() {
        super.onCreate()
        launch {
            DefaultStage {
                PicoTheme {
                    val scope = rememberCoroutineScope()
                    val model = remember { Desk(this@CursorApp,scope) }
                    DisposableEffect(model) {
                        desk = model
                        host?.get()?.onStageReady()
                        onDispose { desk = null; model.close() }
                    }
                    val manager=LocalSpatialContainerRecenterManager.current
                    DisposableEffect(manager,model) {
                        val listener=object:SpatialContainerRecenterListener {
                            override fun onRecenter(){model.recenter()}
                        }
                        manager.register(listener)
                        onDispose{manager.unregister(listener)}
                    }
                    val y=GazeTracking(model.active,model::onLook)
                    RoomTracking(y,model.room,model.active && model.roomEnabled && model.services.panel==null)
                    Workbench(model, y)
                    if(model.active && model.services.panel == null) Pointing(y,model::point)
                    Content(model,y)
                }
            }
        }
    }
}

internal const val BASE = -.25f
internal val center = Pt(0f,-.11f,-1.25f)
