package com.wultonhan.cursorxr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceMeterTest {
    private val meter = VoiceMeter(16_000)
    private var now = 0L

    private fun feed(amplitude: Int, frames: Int = 1): Float {
        repeat(frames) {
            now += 20
            meter.update(amplitude.toLong() * amplitude * 320, 320, now)
        }
        return meter.read(now)
    }

    @Test fun energyHonorsReadLengthAndBothSignedExtremes() {
        val data = shortArrayOf(3, -4, Short.MIN_VALUE, Short.MAX_VALUE)
        assertEquals(25L, pcmEnergy(data, 2))
        assertEquals(25L + 32768L * 32768L + 32767L * 32767L, pcmEnergy(data, 4))
        assertEquals(0f, meter.read(0), 0f)
        meter.update(0, 0, 1)
        assertEquals(0f, meter.read(1), 0f)
    }

    @Test fun backgroundStaysQuietAndDoesNotMaskOnset() {
        for (n in listOf(0, 12, 66, 75, 90, 42)) assertEquals(0f, feed(n), 0f)
        assertEquals(0f, feed(160, 140), 0f)
        assertTrue(feed(3000) > .25f)
    }

    @Test fun voiceRisesQuicklyAndReleasesGradually() {
        val onset = feed(2000)
        val peak = feed(2000, 3)
        val release = feed(0)
        assertTrue(onset in .2f.. .6f)
        assertTrue(peak > .5f && peak > onset)
        assertTrue(release < peak && release > peak * .65f)
        assertEquals(0f, feed(0, 25), 0f)
        assertTrue(feed(32768, 30) in .99f..1f)
    }

    @Test fun stalledRecorderAndClearedTakeGoQuiet() {
        val peak = feed(1200, 6)
        assertTrue(peak > 0f)
        assertEquals(peak / 2, meter.read(now + 160), .0001f)
        assertEquals(0f, meter.read(now + 240), 0f)
        now += 300
        assertEquals(0f, feed(0), 0f)
        feed(4000)
        meter.clear()
        assertEquals(0f, meter.read(now), 0f)
    }

    @Test fun partialBlocksUseElapsedSamplesForSmoothing() {
        val shortReads = VoiceMeter(16_000)
        val full = feed(1500)
        for (t in 5L..20L step 5L) shortReads.update(1500L * 1500 * 80, 80, t)
        assertEquals(full, shortReads.read(now), .01f)
    }
}
