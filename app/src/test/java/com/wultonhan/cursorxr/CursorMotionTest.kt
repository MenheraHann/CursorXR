package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test

class CursorMotionTest {
    private val cursor = CursorMotion()
    private fun frame(ms:Long, listen:Boolean=true, alert:Boolean=false, processing:Boolean=false,
                      edit:Boolean=false, power:Float=0f) {
        cursor.update(ms,listen,alert,processing,edit,power)
    }

    @Test fun silentAndSpokenListeningHaveDifferentSizesAndColors() {
        frame(0)
        val quiet = cursor.size
        val tint = cursor.tint
        frame(160,power=.9f)
        assertTrue(cursor.size > quiet+.06f)
        assertNotEquals(tint,cursor.tint)
        assertEquals(CursorMode.LISTEN,cursor.mode)
        frame(500)
        assertTrue(cursor.size < quiet+.03f)
        assertEquals(tint,cursor.tint)
    }

    @Test fun onlyWorkInProgressSweepsAndEditStartsRippleImmediately() {
        frame(100,processing=true)
        frame(440,processing=true)
        assertEquals(CursorMode.THINK,cursor.mode)
        assertTrue(cursor.sweep in .25f.. .31f)
        frame(460,edit=true)
        assertEquals(CursorMode.ACT,cursor.mode)
        assertEquals(0f,cursor.sweep,0f)
        frame(900)
        assertEquals(.5f,cursor.wave,.001f)
        frame(1340)
        assertEquals(CursorMode.LISTEN,cursor.mode)
        assertEquals(0f,cursor.wave,0f)
    }

    @Test fun aSecondOperationRenewsTheRippleAndAnAlertCancelsIt() {
        frame(100,edit=true)
        frame(700,edit=true)
        frame(920)
        assertEquals(.25f,cursor.wave,.001f)
        frame(980,alert=true,processing=true,edit=true)
        assertEquals(CursorMode.ALERT,cursor.mode)
        frame(1030)
        assertEquals(CursorMode.LISTEN,cursor.mode)
    }

    @Test fun muteAndLifecycleChangesClearStaleActivity() {
        frame(0,edit=true)
        frame(20,listen=false,processing=true,power=1f)
        assertEquals(CursorMode.MUTED,cursor.mode)
        frame(60)
        assertEquals(CursorMode.LISTEN,cursor.mode)
        frame(75,edit=true)
        cursor.reset()
        frame(100)
        assertEquals(CursorMode.LISTEN,cursor.mode)
        frame(140,listen=false,alert=true)
        assertEquals(CursorMode.ALERT,cursor.mode)
    }

    @Test fun arrowOutlineSupportsFanTriangulationAndHasNoTail() {
        val outline = dartOutline()
        for ((i,v) in outline.withIndex()) {
            val (u,w) = outline[(i+1)%outline.size]
            val x=v.first-DART_CENTER
            val y=v.second+DART_CENTER
            assertTrue(x*(w+DART_CENTER) - y*(u-DART_CENTER) > 0f)
        }
        assertEquals(outline.maxOf{it.first}, -outline.minOf{it.second},.001f)
        assertFalse(outline.any{it.first>.65f && -it.second>.65f})
    }

    @Test fun draggingDoesNotRestartTheWaveEveryFrame() {
        fun drag(ms:Long,held:Boolean) {
            cursor.update(ms,true,false,false,true,0f,dragging=held)
        }
        drag(0,true)
        drag(440,true)
        assertEquals(.5f,cursor.wave,.001f)
        drag(950,true)
        assertEquals(1f,cursor.wave,0f)
        assertEquals(CursorMode.ACT,cursor.mode)
        drag(1000,false)
        assertEquals(0f,cursor.wave,0f)
        frame(1880)
        assertEquals(CursorMode.LISTEN,cursor.mode)
    }

    @Test fun aimClearsTheMarkerGraduallyAndReturnsToWakeTargetOnMute() {
        frame(0)
        cursor.update(16,true,false,false,false,0f,pointing=true)
        assertTrue(cursor.aimShift in .001f.. .004f)
        cursor.update(300,true,false,false,false,0f,pointing=true)
        assertEquals(.005f,cursor.aimShift,.0001f)
        cursor.update(600,false,false,false,false,0f,pointing=true)
        assertEquals(0f,cursor.aimShift,0f)
    }

    @Test fun edgeMotionUsesTheWholeClosedOutlineIncludingTheNotch() {
        val points = dartOutline()
        val distances = outlineDistance(points)
        assertEquals(0f,distances.first(),0f)
        val lengths = points.mapIndexed { i, (x,y) ->
            val next = points[(i+1)%points.size]
            kotlin.math.hypot(next.first-x,next.second-y)
        }
        for (i in points.indices) {
            val end = distances.getOrElse(i+1){1f}
            assertTrue(end > distances[i])
            assertEquals(lengths[i]/lengths.sum(),end-distances[i],.00001f)
        }
        frame(200,processing=true)
        frame(1420,processing=true)
        assertEquals(0f,cursor.sweep,.00001f)
    }
}
