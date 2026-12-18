package com.wultonhan.cursorxr

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.platform.LocalSpatialContainerRecenterManager
import com.pico.spatial.ui.platform.SpatialContainerRecenterListener
import kotlinx.coroutines.*

internal const val EYE_PERMISSION = "com.picovr.permission.EYE_TRACKING"

private fun Vector3.point() = Pt(x, y, z)
private fun Quat.forward() = rotateVector(Vector3(0f, 0f, -1f)).point()

/** PICO supplies Stage-space poses for both sensors. An eye rotation needs no second HMD rotation. */
@Composable
internal fun GazeTracking(enabled: Boolean, onPose: (LookPose?) -> Unit): Float {
    val app = LocalContext.current.applicationContext
    val life = LocalLifecycleOwner.current.lifecycle
    val manager = LocalSpatialContainerRecenterManager.current
    val emit by rememberUpdatedState(onPose)
    var height by remember { mutableFloatStateOf(1.45f) }
    var epoch by remember { mutableIntStateOf(0) }
    DisposableEffect(manager) {
        val listener = object : SpatialContainerRecenterListener {
            override fun onRecenter() { epoch++ }
        }
        manager.register(listener)
        onDispose { manager.unregister(listener) }
    }
    val generation = epoch
    val stageFrame = remember(generation) { LookFrame(height) }
    LaunchedEffect(enabled, life, generation) {
        if (!enabled) {
            emit(null)
            return@LaunchedEffect
        }
        if (generation != 0) delay(250)
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var head: LookPose? = null
            var eye: LookPose? = null
            var headMs = 0L
            var eyeMs = 0L
            fun granted() = app.checkSelfPermission(EYE_PERMISSION) == PackageManager.PERMISSION_GRANTED
            val hmdJob = launch {
                var hmd: HMDTrackingProvider? = null
                try {
                    val provider = HMDTrackingProvider()
                    hmd = provider
                    provider.start()
                    provider.dataFlow.collect { data ->
                        if (generation != epoch || provider.state != DataProvider.State.STARTED) return@collect
                        val pose = data.hmdPose
                        head = stageFrame.pose(pose.position.point(), pose.rotation.forward(), false)
                        headMs = SystemClock.uptimeMillis()
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { Log.w("CursorXR", "Head pose unavailable") }
                finally {
                    head = null
                    runCatching { hmd?.stop() }
                }
            }
            val eyeJob = launch {
                // Permission may arrive after the Stage starts. Never retain samples after revocation.
                while (isActive) {
                    while (!granted()) delay(450)
                    var tracker: EyeTrackingProvider? = null
                    try {
                        val provider = EyeTrackingProvider()
                        tracker = provider
                        provider.start()
                        coroutineScope {
                            val collector = launch {
                                var lastStamp: Long? = null
                                provider.dataFlow.collect { data ->
                                    if (generation != epoch || provider.state != DataProvider.State.STARTED ||
                                        data.timestamp == lastStamp) return@collect
                                    lastStamp = data.timestamp
                                    val pose = data.eyePose
                                    eye = stageFrame.pose(pose.position.point(), pose.rotation.forward(), true)
                                    eyeMs = SystemClock.uptimeMillis()
                                }
                            }
                            while (granted()) delay(180)
                            collector.cancel()
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        Log.w("CursorXR", "Eye tracking unavailable, using head direction")
                        return@launch
                    } finally {
                        eye = null
                        runCatching { tracker?.stop() }
                    }
                }
            }
            try {
                while (isActive && epoch == generation) {
                    height = stageFrame.height
                    val permitted = eye != null && granted()
                    if (!permitted) eye = null
                    emit(freshLook(SystemClock.uptimeMillis(), head, headMs, eye, eyeMs, permitted))
                    delay(33)
                }
            } finally {
                eyeJob.cancel()
                hmdJob.cancel()
                emit(null)
            }
        }
    }
    return height
}
