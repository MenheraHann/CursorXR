package com.wultonhan.cursorxr

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandJoint.Index
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

internal const val HAND_PERMISSION = "com.picovr.permission.HAND_TRACKING"

/** Stage axes in metres. Like Workbench, use the recentered eye height, not a moving head anchor. */
@Composable
internal fun Pointing(eye: Float, onRay: (FingerRay?, List<HandSample>) -> Unit) {
    val app = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val emit by rememberUpdatedState(onRay)
    LaunchedEffect(lifecycle, eye) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            emit(null, emptyList())
            // A permission dialog need not cause a new ON_RESUME on every runtime.
            while (app.checkSelfPermission(HAND_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                delay(500)
            }
            val hands = runCatching { HandTrackingProvider() }.getOrElse {
                Log.w("CursorXR", "Hand tracking unavailable", it)
                return@repeatOnLifecycle
            }
            try {
                hands.start()
                hands.sample(eye) { ray, samples -> emit(ray,samples) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CursorXR", "Pointing unavailable", e)
            } finally {
                runCatching { hands.stop() }
                emit(null, emptyList())
            }
        }
    }
}

private suspend fun HandTrackingProvider.sample(eye: Float, emit: (FingerRay?, List<HandSample>) -> Unit) = coroutineScope {
    val filter = PointingFilter()
    var frame: HandTrackingData? = null
    var received = 0L
    // Both coroutines use the main thread. Process only the newest frame once per tick.
    launch {
        dataFlow.collect {
            frame = it
            received = SystemClock.uptimeMillis()
        }
    }
    while (isActive) {
        delay(34)
        val now = SystemClock.uptimeMillis()
        val data = frame
        frame = null
        if (state != DataProvider.State.STARTED || now - received >= 120) {
            emit(null, emptyList())
        } else if (data != null) {
            val left=data.left?.ray(eye)
            val right=data.right?.ray(eye)
            val samples=listOfNotNull(
                data.left?.sampleTip("left",eye,left!=null),
                data.right?.sampleTip("right",eye,right!=null)
            )
            emit(filter.update(now,left,right),samples)
        }
    }
}

internal data class HandSample(val side:String,val tip:Pt?,val pointing:Boolean,
                               val palm:Pt?=null,val middle:Pt?=null)

private fun HandPose.sampleTip(side:String, eye:Float, pointing:Boolean):HandSample? {
    fun at(index:Index):Pt? {
        val p=handJoints.firstOrNull{it.index==index}?.position ?:return null
        if(!p.isFinite() || (p.x==0f && p.y==0f && p.z==0f))return null
        return Pt(p.x,p.y-eye,p.z)
    }
    val tip=at(Index.INDEX_TIP)
    val palm=at(Index.PALM)
    val middle=at(Index.MIDDLE_TIP)
    if(tip==null && palm==null && middle==null)return null
    return HandSample(side,tip,pointing,palm,middle)
}

private fun HandPose.ray(eye: Float): FingerRay? {
    fun local(index: Index): Pt? {
        val p = handJoints.firstOrNull { it.index == index }?.position ?: return null
        if (!p.isFinite() || (p.x == 0f && p.y == 0f && p.z == 0f)) return null
        return Pt(p.x, p.y - eye, p.z)
    }
    return pointingRay(
        local(Index.INDEX_PROXIMAL) ?: return null,
        local(Index.INDEX_INTERMEDIATE) ?: return null,
        local(Index.INDEX_TIP) ?: return null,
        local(Index.MIDDLE_PROXIMAL) ?: return null,
        local(Index.MIDDLE_TIP) ?: return null,
        local(Index.RING_PROXIMAL) ?: return null,
        local(Index.RING_TIP) ?: return null
    )
}

internal data class FingerRay(val origin: Pt, val direction: Pt)

private operator fun Pt.minus(b: Pt) = Pt(x - b.x, y - b.y, z - b.z)
private fun Pt.dot(b: Pt) = x * b.x + y * b.y + z * b.z
private fun Pt.length() = sqrt(dot(this))
private fun Pt.unit(): Pt {
    val n = length()
    return Pt(x / n, y / n, z / n)
}
private fun Pt.towards(b: Pt, t: Float) = Pt(x + (b.x - x) * t, y + (b.y - y) * t, z + (b.z - z) * t)

/** Use the full finger as the baseline. A shorter last phalanx amplifies tracking noise. */
internal fun pointingRay(
    base: Pt, bend: Pt, tip: Pt, middleBase: Pt, middleTip: Pt, ringBase: Pt, ringTip: Pt
): FingerRay? {
    val axis = tip - base
    val length = axis.length()
    if (length !in 0.042f..0.132f) return null
    val a = bend - base
    val b = tip - bend
    if (a.length() !in 0.012f..0.080f || b.length() !in 0.012f..0.080f) return null
    if (a.unit().dot(b.unit()) < .82f) return null
    // Compare extension along the index axis relative to hand size. Ignore open palms and V signs.
    val direction = axis.unit()
    fun folded(offset: Pt) = offset.length() <= .15f && offset.dot(direction) < length * .72f
    if (!folded(middleTip - middleBase) || !folded(ringTip - ringBase)) return null
    return FingerRay(tip, direction)
}

/** Drop the ray immediately on loss, but reserve the active hand through brief occlusions. */
internal class PointingFilter {
    private var rightHand: Boolean? = null
    private var previous: FingerRay? = null
    private var lastSeen = 0L

    fun update(now: Long, left: FingerRay?, right: FingerRay?): FingerRay? {
        if (now - lastSeen >= 120) {
            rightHand = null
            previous = null
        }
        val useRight = rightHand ?: (right != null)
        val sample = (if (useRight) right else left) ?: return null
        val old = previous
        rightHand = useRight
        lastSeen = now
        // Require two consistent samples on acquisition or after an implausible tracking jump.
        if (old == null || (sample.origin - old.origin).length() > .18f ||
            old.direction.dot(sample.direction) < .80f) {
            previous = sample
            return null
        }
        val motion = (sample.origin - old.origin).length() * 12f +
            (sample.direction - old.direction).length() * 2.5f
        val t = (.22f + motion).coerceAtMost(.82f)
        return FingerRay(
            old.origin.towards(sample.origin, t),
            old.direction.towards(sample.direction, t).unit()
        ).also { previous = it }
    }
}
