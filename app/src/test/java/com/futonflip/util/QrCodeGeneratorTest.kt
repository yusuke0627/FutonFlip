package com.futonflip.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun encodeBitMatrixGeneratesSquareQrWithDarkAndLightModules() {
        val matrix = QrCodeGenerator.encodeBitMatrix("http://192.168.1.10:8080", sizePx = 256)
        assertEquals(256, matrix.width)
        assertEquals(256, matrix.height)

        var darkCount = 0
        var lightCount = 0
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) darkCount++ else lightCount++
            }
        }
        assertTrue("QR code should contain dark modules", darkCount > 0)
        assertTrue("QR code should contain light modules", lightCount > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankContentThrows() {
        QrCodeGenerator.encodeBitMatrix("   ", sizePx = 256)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveSizeThrows() {
        QrCodeGenerator.encodeBitMatrix("http://192.168.1.10:8080", sizePx = 0)
    }
}
