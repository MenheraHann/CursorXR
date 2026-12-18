package com.wultonhan.cursorxr

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import com.pico.spatial.ml.readback.readbackContent
import com.pico.spatial.ml.securemr.Pipeline
import com.pico.spatial.ml.securemr.SpatialMLInstance
import com.pico.spatial.ml.securemr.SpatialMLSession
import com.pico.spatial.ml.securemr.Tensor
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal const val CAMERA_PERMISSION = Manifest.permission.CAMERA
private const val SIDE = 256

/** The L1 norm of an 8-bit grayscale frame is its sum. Exposure, not ambient lux.
 * A zero read may be an unpopulated tensor from a rejected or incomplete run. */
internal fun cameraBrightness(sum: Float): String {
    val full = 255f * SIDE * SIDE
    if (!sum.isFinite() || sum <= 0f || sum > full) return "未取得有效的透视画面"
    return "透视画面平均亮度 " + (100f * (sum / full)).roundToInt() + "%"
}

/** Explicit voice command only. RGB and grayscale tensors live inside the PICO
 * service. Only a single number is read back. There is no repeating capture. */
internal class CameraSense(private val app: Application) {
    private val pending = AtomicReference<Job?>(null)
    private fun allowed() = app.checkSelfPermission(CAMERA_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun status(): String = when {
        !allowed() -> "相机未授权"
        pending.get()?.isActive == true -> "正在检测画面亮度"
        else -> "相机已授权，待命"
    }

    fun stop() { pending.get()?.cancel() }

    suspend fun sample(): String = coroutineScope {
        if (!allowed()) return@coroutineScope "未授权相机，请在系统权限中允许"
        val job = currentCoroutineContext().job
        if (!pending.compareAndSet(null, job)) return@coroutineScope "已有亮度检测任务"
        try {
            withTimeoutOrNull(6_000L) {
                withContext(Dispatchers.IO) { readOnce() }
            } ?: "透视相机响应超时"
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: SecurityException) {
            "系统未允许读取透视画面"
        } catch (_: LinkageError) {
            "设备不支持相机感知服务"
        } catch (_: Exception) {
            "未能读取透视亮度，请检查相机权限与系统支持"
        } finally {
            pending.compareAndSet(job, null)
        }
    }

    private suspend fun readOnce(): String {
        val instance = SpatialMLInstance.create(app)
        while (!instance.ready) delay(80)
        currentCoroutineContext().ensureActive()
        val session = instance.createSession(
            SpatialMLSession.InitInfo(SIDE, SIDE, 0, 0, 0, SpatialMLSession.ContainerType.DISABLED)
        ) ?: return "相机感知服务不可用"
        val total = session.newGlobalTensor(
            Tensor.MultiDimensionalInitInfo(Tensor.DataType.FLOAT32, intArrayOf(1, 1))
        )
        val pipeline = session.newPipeline()
        val rgb = pipeline.newLocalTensor(
            Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8G8B8_U, intArrayOf(SIDE, SIDE))
        )
        val gray = pipeline.newLocalTensor(
            Tensor.MultiDimensionalInitInfo(Tensor.DataType.Image.R8_U, intArrayOf(SIDE, SIDE))
        )
        pipeline.rectifiedVSTAccess(rgb, null, null, null)
        pipeline.convertColor(Pipeline.ColorConversion.RGB_TO_GRAY, rgb, gray)
        pipeline.norm(Pipeline.NormType.L1, gray, total)
        currentCoroutineContext().ensureActive()
        if (!allowed()) return "相机权限已关闭"
        pipeline.submit(emptyMap(), null, null)
        currentCoroutineContext().ensureActive()
        // readbackContent waits for the writer. Its shared-memory mapping must
        // always be released, even if the app was backgrounded while waiting.
        return total.readbackContent().use { content ->
            currentCoroutineContext().ensureActive()
            if (!allowed()) return@use "相机权限已关闭"
            val data = content.buffer.duplicate().order(ByteOrder.nativeOrder())
            data.rewind()
            if (data.remaining() != Float.SIZE_BYTES) return@use "未取得有效的亮度数据"
            cameraBrightness(data.float)
        }
    }
}
