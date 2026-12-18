package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class GazeTest {
    private val forward = Pt(0f, 0f, -1f)
    private val eye = LookPose(Pt(.03f, 0f, 0f), Pt(1f, 0f, 0f), true)
    private val head = LookPose(Pt(0f, 0f, 0f), forward, false)

    @Test fun chooseOnlyFreshAuthorizedEye() {
        assertSame(eye, freshLook(1000, head, 990, eye, 900, true))
        assertSame(head, freshLook(1000, head, 990, eye, 995, false))
        assertSame(head, freshLook(1000, head, 990, eye, 879, true))
        assertNull(freshLook(1000, head, 879, eye, 870, true))
        assertNull(freshLook(1000, null, 990, eye, 1010, true))
    }

    @Test fun stageCoordinatesFollowMovementAndRecenter() {
        val frame = LookFrame()
        assertEquals(head, frame.pose(Pt(0f, 1.75f, 0f), forward, false))
        val sample = frame.pose(Pt(.5f, 1.25f, .75f), Pt(.99f, 0f, 0f), true)!!
        assertEquals(Pt(.5f, -.5f, .75f), sample.origin)
        assertEquals(eye.direction, sample.direction)
        assertTrue(sample.eyes)
        val recentered = LookFrame(frame.height)
        assertEquals(1.75f, recentered.height, 0f)
        assertEquals(head, recentered.pose(Pt(0f, 1.25f, 0f), forward, false))
        assertEquals(1.25f, recentered.height, 0f)
    }

    @Test fun badFramesAreNeverValidTargets() {
        val frame = LookFrame()
        val invalid = Pt(Float.NaN, 2f, 0f)
        val zero = Pt(0f, 0f, 0f)
        assertNull(frame.pose(invalid, forward, false))
        assertNull(frame.pose(zero, forward, true))
        assertNull(frame.pose(Pt(0f, 2f, 0f), zero, false))
        assertNull(frame.pose(Pt(0f, 2f, 0f), invalid, true))
        assertEquals(1.45f, frame.height, 0f)
        assertNull(freshLook(1, eye, 1, head, 1, true))
    }
}
