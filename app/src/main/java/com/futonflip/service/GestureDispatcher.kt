package com.futonflip.service

import com.futonflip.model.CommandType
import com.futonflip.model.ReadingDirection
import kotlinx.coroutines.flow.StateFlow

/**
 * ジェスチャー実行結果。
 */
enum class DispatchResult {
    DISPATCHED,
    SERVICE_NOT_ENABLED,
    BUSY_OR_COOLDOWN,
    UNSUPPORTED_COMMAND,
    FAILED,
}

/**
 * サーバー層からジェスチャー実行を抽象化するためのインターフェース。
 */
interface GestureDispatcher {
    val isEnabled: StateFlow<Boolean>

    fun dispatch(
        command: CommandType,
        readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
        dx: Float = 0f,
        dy: Float = 0f,
        scrollRatio: Float? = null,
    ): DispatchResult
}
