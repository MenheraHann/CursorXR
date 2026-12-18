package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class CursorGlassTest {
    private val clock=LensRefresh()
    private val eye=Pt(0f,0f,0f)
    private val lens=Pt(.05f,-.1f,-1.25f)

    @Test fun onlyCaptureWhenThereAreGeometricProps() {
        assertFalse(clock.due(0,eye,lens,1.6f))
        clock.changed(20)
        assertTrue(clock.due(20,eye,lens,1.6f))
        clock.clear()
        assertFalse(clock.due(200,eye,lens,1.6f))
        clock.changed(205)
        assertTrue(clock.due(205,eye,lens,1.6f))
    }

    @Test fun motionRespectsBudgetAndSettlesAfterSlowFrame() {
        clock.changed(0)
        assertTrue(clock.due(0,eye,lens,1.6f))
        assertFalse(clock.due(17,eye,lens,1.6f))
        assertTrue(clock.due(34,eye,lens,1.6f))
        assertTrue(clock.due(880,eye,lens,1.6f))
        assertFalse(clock.due(1200,eye,lens,1.6f))
        clock.changed(1250)
        assertTrue(clock.due(1250,eye,lens,1.6f))
    }

    @Test fun trackViewerChangesAndFlightWithoutRefreshingOnJitter() {
        clock.changed(0)
        assertTrue(clock.due(501,eye,lens,1.6f))
        assertFalse(clock.due(560,Pt(.001f,0f,0f),lens,1.6f))
        assertTrue(clock.due(610,Pt(.007f,0f,0f),lens,1.6f))
        assertTrue(clock.due(680,Pt(.007f,0f,0f),lens,1.7f))
        assertTrue(clock.due(760,Pt(.007f,0f,0f),lens.copy(x=.2f),1.7f))
    }
}
