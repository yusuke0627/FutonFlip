package com.futonflip.model

/**
 * 画面上で実行するスワイプジェスチャーの座標および所要時間。
 */
data class SwipeGesture(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val durationMs: Long,
)

/**
 * 画面サイズと綴じ方向から、Kindle等で誤タップになりにくいスワイプ座標を算出する。
 *
 * - 横スワイプはAndroidの「戻る」エッジジェスチャー領域（左右端5〜10%）を避けるため 20%〜80% を使用。
 * - 縦スワイプは通知シェード誤引き下げを避けるため 28%〜72% を使用。
 */
object GestureCalculator {
    const val PAGE_TURN_DURATION_MS: Long = 180L
    const val DEFAULT_SCROLL_RATIO: Float = 0.24f
    const val MIN_SCROLL_RATIO: Float = 0.10f
    const val MAX_SCROLL_RATIO: Float = 0.44f

    private const val HORIZONTAL_START_RATIO = 0.80f
    private const val HORIZONTAL_END_RATIO = 0.20f
    private const val CENTER_RATIO = 0.50f
    private const val SCROLL_BASE_DURATION_MS = 240L
    private const val SCROLL_DURATION_PER_RATIO = 300f

    fun calculate(
        command: CommandType,
        screenWidth: Int,
        screenHeight: Int,
        readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
        scrollRatio: Float? = null,
    ): SwipeGesture? {
        require(screenWidth > 0) { "screenWidth must be positive, got $screenWidth" }
        require(screenHeight > 0) { "screenHeight must be positive, got $screenHeight" }

        val w = screenWidth.toFloat()
        val h = screenHeight.toFloat()

        return when (command) {
            CommandType.NEXT_PAGE -> {
                if (readingDirection == ReadingDirection.LEFT_TO_RIGHT) {
                    SwipeGesture(
                        startX = w * HORIZONTAL_START_RATIO,
                        startY = h * CENTER_RATIO,
                        endX = w * HORIZONTAL_END_RATIO,
                        endY = h * CENTER_RATIO,
                        durationMs = PAGE_TURN_DURATION_MS,
                    )
                } else {
                    SwipeGesture(
                        startX = w * HORIZONTAL_END_RATIO,
                        startY = h * CENTER_RATIO,
                        endX = w * HORIZONTAL_START_RATIO,
                        endY = h * CENTER_RATIO,
                        durationMs = PAGE_TURN_DURATION_MS,
                    )
                }
            }

            CommandType.PREV_PAGE -> {
                if (readingDirection == ReadingDirection.LEFT_TO_RIGHT) {
                    SwipeGesture(
                        startX = w * HORIZONTAL_END_RATIO,
                        startY = h * CENTER_RATIO,
                        endX = w * HORIZONTAL_START_RATIO,
                        endY = h * CENTER_RATIO,
                        durationMs = PAGE_TURN_DURATION_MS,
                    )
                } else {
                    SwipeGesture(
                        startX = w * HORIZONTAL_START_RATIO,
                        startY = h * CENTER_RATIO,
                        endX = w * HORIZONTAL_END_RATIO,
                        endY = h * CENTER_RATIO,
                        durationMs = PAGE_TURN_DURATION_MS,
                    )
                }
            }

            CommandType.SCROLL_DOWN, CommandType.SCROLL_UP -> {
                val effectiveRatio = (scrollRatio ?: DEFAULT_SCROLL_RATIO)
                    .coerceIn(MIN_SCROLL_RATIO, MAX_SCROLL_RATIO)
                val halfSpan = effectiveRatio / 2f
                val bottomY = h * (CENTER_RATIO + halfSpan)
                val topY = h * (CENTER_RATIO - halfSpan)
                val durationMs = SCROLL_BASE_DURATION_MS + (effectiveRatio * SCROLL_DURATION_PER_RATIO).toLong()

                if (command == CommandType.SCROLL_DOWN) {
                    SwipeGesture(
                        startX = w * CENTER_RATIO,
                        startY = bottomY,
                        endX = w * CENTER_RATIO,
                        endY = topY,
                        durationMs = durationMs,
                    )
                } else {
                    SwipeGesture(
                        startX = w * CENTER_RATIO,
                        startY = topY,
                        endX = w * CENTER_RATIO,
                        endY = bottomY,
                        durationMs = durationMs,
                    )
                }
            }

            CommandType.CURSOR_MOVE,
            CommandType.CURSOR_CLICK,
            CommandType.CURSOR_HIDE,
            CommandType.NAV_BACK,
            CommandType.NAV_HOME,
            CommandType.PING,
            -> null
        }
    }
}
