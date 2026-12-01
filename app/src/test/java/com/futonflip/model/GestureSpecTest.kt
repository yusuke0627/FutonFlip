package com.futonflip.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureSpecTest {

    @Test
    fun nextPageLeftToRightSwipesRightToLeft() {
        val swipe = GestureCalculator.calculate(
            command = CommandType.NEXT_PAGE,
            screenWidth = 1000,
            screenHeight = 2000,
            readingDirection = ReadingDirection.LEFT_TO_RIGHT,
        )
        assertNotNull(swipe)
        swipe!!
        assertEquals(800f, swipe.startX, 0.01f)
        assertEquals(200f, swipe.endX, 0.01f)
        assertEquals(1000f, swipe.startY, 0.01f)
        assertEquals(1000f, swipe.endY, 0.01f)
        assertEquals(GestureCalculator.PAGE_TURN_DURATION_MS, swipe.durationMs)
    }

    @Test
    fun nextPageRightToLeftReversesHorizontalDirection() {
        val swipe = GestureCalculator.calculate(
            command = CommandType.NEXT_PAGE,
            screenWidth = 1000,
            screenHeight = 2000,
            readingDirection = ReadingDirection.RIGHT_TO_LEFT,
        )
        assertNotNull(swipe)
        swipe!!
        assertEquals(200f, swipe.startX, 0.01f)
        assertEquals(800f, swipe.endX, 0.01f)
    }

    @Test
    fun prevPageRespectsReadingDirection() {
        val ltr = GestureCalculator.calculate(
            command = CommandType.PREV_PAGE,
            screenWidth = 1200,
            screenHeight = 800,
            readingDirection = ReadingDirection.LEFT_TO_RIGHT,
        )!!
        val rtl = GestureCalculator.calculate(
            command = CommandType.PREV_PAGE,
            screenWidth = 1200,
            screenHeight = 800,
            readingDirection = ReadingDirection.RIGHT_TO_LEFT,
        )!!
        assertTrue(ltr.startX < ltr.endX)
        assertTrue(rtl.startX > rtl.endX)
    }

    @Test
    fun scrollDownAndUpUseDefaultRatioAndAvoidSystemEdgeBars() {
        val down = GestureCalculator.calculate(
            command = CommandType.SCROLL_DOWN,
            screenWidth = 1000,
            screenHeight = 2000,
        )!!
        // デフォルト scrollRatio = 0.24 -> 0.62H(1240) -> 0.38H(760)
        assertEquals(500f, down.startX, 0.01f)
        assertEquals(500f, down.endX, 0.01f)
        assertEquals(1240f, down.startY, 0.01f)
        assertEquals(760f, down.endY, 0.01f)
        assertTrue(down.durationMs in 250L..400L)

        val up = GestureCalculator.calculate(
            command = CommandType.SCROLL_UP,
            screenWidth = 1000,
            screenHeight = 2000,
        )!!
        assertEquals(760f, up.startY, 0.01f)
        assertEquals(1240f, up.endY, 0.01f)
    }

    @Test
    fun scrollRespectsVariableRatioAndClampsBounds() {
        val shortScroll = GestureCalculator.calculate(
            command = CommandType.SCROLL_DOWN,
            screenWidth = 1000,
            screenHeight = 2000,
            scrollRatio = 0.02f, // MIN_SCROLL_RATIO (0.10) にクランプ
        )!!
        assertEquals(1100f, shortScroll.startY, 0.01f)
        assertEquals(900f, shortScroll.endY, 0.01f)

        val longScroll = GestureCalculator.calculate(
            command = CommandType.SCROLL_DOWN,
            screenWidth = 1000,
            screenHeight = 2000,
            scrollRatio = 0.90f, // MAX_SCROLL_RATIO (0.44) にクランプ
        )!!
        assertEquals(1440f, longScroll.startY, 0.01f)
        assertEquals(560f, longScroll.endY, 0.01f)
        assertTrue(longScroll.durationMs > shortScroll.durationMs)
    }

    @Test
    fun pingReturnsNullGesture() {
        assertNull(
            GestureCalculator.calculate(
                command = CommandType.PING,
                screenWidth = 1000,
                screenHeight = 2000,
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveScreenWidthThrows() {
        GestureCalculator.calculate(
            command = CommandType.NEXT_PAGE,
            screenWidth = 0,
            screenHeight = 2000,
        )
    }
}
