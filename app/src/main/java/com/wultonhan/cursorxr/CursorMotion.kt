package com.wultonhan.cursorxr

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

internal enum class CursorMode { LISTEN, THINK, ACT, MUTED, ALERT }

/** Frame-clock driven, independent of rendering frequency. The tip stays fixed during changes of scale. */
internal class CursorMotion {
    var mode = CursorMode.MUTED
        private set
    var size = 1f
        private set
    var tint = 0xffffff
        private set
    var sweep = 0f
        private set
    var wave = 0f
        private set
    var aimShift = 0f
        private set
    private var wasDragging = false
    private var previous = -1L
    private var entered = 0L
    private var actionAt = -1L
    private var startColor = tint
    private val tau = (2 * PI).toFloat()

    fun reset() {
        previous = -1L
        wasDragging = false
        aimShift = 0f
        actionAt = -1L
    }

    fun update(ms: Long, listening: Boolean, alert: Boolean, processing: Boolean, edit: Boolean, level: Float,
               pointing: Boolean = false, dragging: Boolean = false) {
        // A drag changes the scene every frame. Keep one pulse on pickup and one on release.
        if ((edit && !dragging) || dragging != wasDragging) actionAt = ms
        wasDragging = dragging
        if (!listening || alert || processing) actionAt = -1L
        val next = when {
            alert -> CursorMode.ALERT
            !listening -> CursorMode.MUTED
            processing -> CursorMode.THINK
            actionAt >= 0 && (dragging || ms - actionAt < 880) -> CursorMode.ACT
            else -> CursorMode.LISTEN
        }
        if (next != mode || previous < 0) {
            mode = next
            entered = ms
            startColor = tint
        }
        val age = (ms - entered) * .001f
        val power = level.coerceIn(0f, 1f)
        wave = 0f
        sweep = 0f
        val color: Int
        val radius: Float
        when (mode) {
            CursorMode.LISTEN -> {
                color = blend(0xe8f6ff, 0x79fbe3, (power * 1.6f).coerceAtMost(1f))
                radius = 1f + .009f * sin(tau * age / 3.2f) + .085f * power
            }
            CursorMode.THINK -> {
                color = 0xc6a6ff
                sweep = (age / 1.22f) % 1f
                radius = .977f + .018f * sin(tau * age / 1.22f)
            }
            CursorMode.ACT -> {
                color = 0xffcf81
                wave = ((ms - actionAt) / 880f).coerceAtMost(1f)
                radius = 1.02f - .115f * exp(-age * 5f) * kotlin.math.cos(16f * age)
            }
            CursorMode.MUTED -> {
                color = 0xa6b3c2
                radius = .88f
            }
            CursorMode.ALERT -> {
                val beat = sin(tau * age / .74f).coerceAtLeast(0f)
                color = blend(0xff8f79, 0xffc7b9, beat)
                radius = .955f + .07f * beat
            }
        }
        val dt = if (previous < 0) 1f else (ms - previous).coerceAtLeast(0) * .001f
        val transition = if (previous < 0) 1f else (age / .11f).coerceAtMost(1f)
        tint = blend(startColor, color, transition)
        size += (radius - size) * (1f - exp(-dt * 24))
        val offset = if (pointing && listening) .005f else 0f
        aimShift += (offset - aimShift) * (1f - exp(-dt * 25))
        if (kotlin.math.abs(offset - aimShift) < .0001f) aimShift = offset
        previous = ms
    }
}

internal fun blend(a:Int,b:Int,t:Float):Int {
    fun channel(shift:Int):Int {
        val from = (a shr shift) and 255
        val to = (b shr shift) and 255
        return (from + (to - from) * t + .5f).toInt() shl shift
    }
    return channel(16) or channel(8) or channel(0)
}
