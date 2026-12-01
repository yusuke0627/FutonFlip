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
    const val SCROLL_DURATION_MS: Long = 280L

    private const val HORIZONTAL_START_RATIO = 0.80f
    private const val HORIZONTAL_END_RATIO = 0.20f
    private const val CENTER_RATIO = 0.50f
    private const val VERTICAL_BOTTOM_RATIO = 0.72f
    private const val VERTICAL_TOP_RATIO = 0.28f

    fun calculate(
        command: CommandType,
        screenWidth: Int,
        screenHeight: Int,
        readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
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

            CommandType.SCROLL_DOWN -> SwipeGesture(
                startX = w * CENTER_RATIO,
                startY = h * VERTICAL_BOTTOM_RATIO,
                endX = w * CENTER_RATIO,
                endY = h * VERTICAL_TOP_RATIO,
                durationMs = SCROLL_DURATION_MS,
            )

            CommandType.SCROLL_UP -> SwipeGesture(
                startX = w * CENTER_RATIO,
                startY = h * VERTICAL_TOP_RATIO,
                endX = w * CENTER_RATIO,
                endY = h * VERTICAL_BOTTOM_RATIO,
                durationMs = SCROLL_DURATION_MS,
            )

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
