package com.wultonhan.cursorxr

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Shared by the visual envelope and the existing utterance endpoint detector. */
internal fun pcmEnergy(pcm: ShortArray, count: Int): Long {
    var energy = 0L
    for (i in 0 until count) energy += pcm[i].toInt() * pcm[i]
    return energy
}

/** One microphone take. Only the capture worker writes, the renderer polls read(). */
internal class VoiceMeter(private val rate: Int) {
    private var floor = 48f
    private var open = false
    @Volatile private var envelope = 0f
    @Volatile private var lastMs = 0L

    fun update(energy: Long, count: Int, nowMs: Long) {
        if (count <= 0) return
        if (nowMs - lastMs > 240) clear()
        val rms = sqrt(energy.toFloat() / count)
        val seconds = count.toFloat() / rate
        // Adapt to steady background hum without learning a loud voice as the floor.
        val noise = rms.coerceIn(48f, 180f)
        floor += (noise - floor) * (1f - exp(-seconds / if (noise > floor) .8f else .16f))
        open = rms > floor * if (open) 1.5f else 2f
        val gate = floor * 1.5f
        val target = if (open) (ln(rms / gate) / ln(6000f / gate)).coerceIn(0f, 1f) else 0f
        // Time constants remain stable when AudioRecord returns partial blocks.
        val before = envelope
        val tau = if (target > before) .03f else .09f
        val next = before + (target - before) * (1f - exp(-seconds / tau))
        envelope = if (next < .01f && !open) 0f else next
        lastMs = nowMs
    }

    fun read(nowMs: Long): Float {
        // Fade out a stalled nonblocking read even before the recorder times out.
        val age = nowMs - lastMs
        return when {
            age <= 80 -> envelope
            age >= 240 -> 0f
            else -> envelope * ((240 - age) / 160f)
        }
    }

    fun clear() {
        envelope = 0f
        floor = 48f
        open = false
    }
}
