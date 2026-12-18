package com.wultonhan.cursorxr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class PointingTest {
    private val base = Pt(.1f, -.15f, -.32f)
    private val middle = base.copy(x = .12f)
    private val ring = base.copy(x = .14f)
    private val tip = base.copy(z = -.40f)
    private fun point(
        knuckle: Pt = base.copy(z = -.36f),
        indexTip: Pt = tip,
        middleTip: Pt = middle.copy(y = -.19f),
        ringTip: Pt = ring.copy(y = -.19f)
    ) = pointingRay(base, knuckle, indexTip, middle, middleTip, ring, ringTip)

    @Test fun fingertipOriginAndForwardDirection() {
        val ray = checkNotNull(point())
        assertEquals(tip, ray.origin)
        assertEquals(Pt(0f, 0f, -1f), ray.direction)
    }

    @Test fun diagonalUsesWorldAxesAndNormalizes() {
        val ray = checkNotNull(point(Pt(.12f, -.16f, -.35f), Pt(.14f, -.17f, -.38f)))
        val n = sqrt(14f)
        assertEquals(2f / n, ray.direction.x, 1e-5f)
        assertEquals(-1f / n, ray.direction.y, 1e-5f)
        assertEquals(-3f / n, ray.direction.z, 1e-5f)
    }

    @Test fun rejectOpenPalmAndPartiallyOpenHand() {
        assertNull(point(middleTip = middle.copy(z = -.41f), ringTip = ring.copy(z = -.4f)))
        assertNull(point(middleTip = middle.copy(z = -.41f)))
        assertNull(point(ringTip = ring.copy(z = -.4f)))
    }

    @Test fun rejectBentMissingOrMalformedIndex() {
        assertNull(point(knuckle = base.copy(z = -.36f, y = -.19f)))
        assertNull(point(knuckle = base))
        assertNull(point(indexTip = base))
        assertNull(point(indexTip = tip.copy(y = Float.NaN)))
        assertNull(point(indexTip = tip.copy(z = Float.NEGATIVE_INFINITY)))
        assertNull(point(middleTip = middle.copy(x = Float.NaN)))
    }

    @Test fun lockFirstHandAcrossOcclusionAndRequireTwoSamplesToSwitch() {
        val l = checkNotNull(point())
        val r = l.copy(origin = l.origin.copy(x = -.1f))
        val f = PointingFilter()
        assertNull(f.update(0, l, null))
        assertEquals(l, f.update(34, l, r))
        assertNull(f.update(68, null, r))
        assertEquals(l, f.update(102, l, r))
        assertNull(f.update(136, null, r))
        assertNull(f.update(240, null, r))
        assertEquals(r, f.update(274, l, r))
        assertNull(f.update(308, null, null))
    }

    @Test fun reduceJitterAndRejectLargeJump() {
        val ray = checkNotNull(point())
        val f = PointingFilter()
        assertNull(f.update(0, null, ray))
        val jitter = ray.copy(origin = tip.copy(x = .102f), direction = Pt(.01f, 0f, -.99995f))
        val filtered = checkNotNull(f.update(34, null, jitter))
        assertTrue(filtered.origin.x > tip.x && filtered.origin.x < .101f)
        val d = filtered.direction
        assertTrue(d.x > 0 && d.x < .005f)
        assertEquals(1f, d.x*d.x + d.y*d.y + d.z*d.z, 1e-5f)
        assertNull(f.update(68, null, ray.copy(origin = tip.copy(x = .45f))))
    }
}
