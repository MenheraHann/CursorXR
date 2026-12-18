package com.wultonhan.cursorxr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSenseTest {
    @Test fun meanFrameLevel() {
        assertEquals("透视画面平均亮度 50%", cameraBrightness(128f * 256 * 256))
        assertEquals("透视画面平均亮度 100%", cameraBrightness(255f * 256 * 256))
        assertEquals("透视画面平均亮度 25%", cameraBrightness(64f * 256 * 256))
    }

    @Test fun refuseInvalidOrUnpopulatedReadback() {
        for (bad in listOf(-1f, 0f, Float.NaN, Float.POSITIVE_INFINITY, 256f * 256 * 256)) {
            assertTrue(cameraBrightness(bad).startsWith("未取得"))
        }
    }
}
