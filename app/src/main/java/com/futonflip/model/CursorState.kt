package com.futonflip.model

/**
 * 画面上のカーソル座標を管理するステートマシン（純Kotlin実装）。
 */
class CursorState(
    private val sensitivity: Float = DEFAULT_SENSITIVITY,
) {
    private var initialized = false
    private var currentX: Float = 0f
    private var currentY: Float = 0f

    fun position(screenWidth: Int, screenHeight: Int): Pair<Float, Float> {
        require(screenWidth > 0) { "screenWidth must be positive, got $screenWidth" }
        require(screenHeight > 0) { "screenHeight must be positive, got $screenHeight" }

        if (!initialized) {
            currentX = screenWidth / 2f
            currentY = screenHeight / 2f
            initialized = true
        } else {
            currentX = currentX.coerceIn(0f, (screenWidth - 1).toFloat())
            currentY = currentY.coerceIn(0f, (screenHeight - 1).toFloat())
        }
        return currentX to currentY
    }

    fun moveBy(
        dx: Float,
        dy: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): Pair<Float, Float> {
        val (baseX, baseY) = position(screenWidth, screenHeight)
        currentX = (baseX + dx * sensitivity).coerceIn(0f, (screenWidth - 1).toFloat())
        currentY = (baseY + dy * sensitivity).coerceIn(0f, (screenHeight - 1).toFloat())
        return currentX to currentY
    }

    fun reset() {
        initialized = false
        currentX = 0f
        currentY = 0f
    }

    companion object {
        const val DEFAULT_SENSITIVITY: Float = 2.2f
    }
}
