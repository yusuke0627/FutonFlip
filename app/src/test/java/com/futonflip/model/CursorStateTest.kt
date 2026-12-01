package com.futonflip.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorStateTest {

    @Test
    fun initializesAtScreenCenter() {
        val state = CursorState(sensitivity = 2.0f)
        val (x, y) = state.position(screenWidth = 1000, screenHeight = 2000)
        assertEquals(500f, x, 0.01f)
        assertEquals(1000f, y, 0.01f)
    }

    @Test
    fun moveByAppliesSensitivityAndClampsToScreenBounds() {
        val state = CursorState(sensitivity = 2.0f)

        val (x1, y1) = state.moveBy(dx = 100f, dy = -50f, screenWidth = 1000, screenHeight = 2000)
        assertEquals(700f, x1, 0.01f)
        assertEquals(900f, y1, 0.01f)

        // 右下端を超えてもクランプされること
        val (x2, y2) = state.moveBy(dx = 500f, dy = 1000f, screenWidth = 1000, screenHeight = 2000)
        assertEquals(999f, x2, 0.01f)
        assertEquals(1999f, y2, 0.01f)

        // 左上端を超えても0にクランプされること
        val (x3, y3) = state.moveBy(dx = -1000f, dy = -2000f, screenWidth = 1000, screenHeight = 2000)
        assertEquals(0f, x3, 0.01f)
        assertEquals(0f, y3, 0.01f)
    }

    @Test
    fun clampsPositionAfterScreenRotation() {
        val state = CursorState(sensitivity = 1.0f)
        state.moveBy(dx = 0f, dy = 900f, screenWidth = 1000, screenHeight = 2000)

        // 横向きに回転して高さが1000に縮んだ場合
        val (x, y) = state.position(screenWidth = 2000, screenHeight = 1000)
        assertEquals(500f, x, 0.01f)
        assertEquals(999f, y, 0.01f)
    }
}
