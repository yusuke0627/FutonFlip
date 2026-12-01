package com.futonflip.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * iPhoneリモコンから送信される操作コマンド種別。
 */
@Serializable
enum class CommandType {
    NEXT_PAGE,
    PREV_PAGE,
    SCROLL_DOWN,
    SCROLL_UP,
    CURSOR_MOVE,
    CURSOR_CLICK,
    CURSOR_HIDE,
    NAV_BACK,
    NAV_HOME,
    PING,
}

/**
 * 書籍の綴じ方向（ページめくり方向）。
 * - LEFT_TO_RIGHT: 左綴じ（横書き・洋書。次へ＝右から左スワイプ）
 * - RIGHT_TO_LEFT: 右綴じ（縦書き日本語小説・漫画。次へ＝左から右スワイプ）
 */
@Serializable
enum class ReadingDirection {
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT,
}

/**
 * クライアント（iPhone）からサーバーへ送信するJSONメッセージ。
 */
@Serializable
data class ClientMessage(
    val type: CommandType,
    val readingDirection: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scrollRatio: Float? = null,
)

/**
 * サーバー（Android）からクライアントへ返却するJSONメッセージ。
 */
@Serializable
data class ServerMessage(
    val type: String,
    val command: String? = null,
    val accessibilityEnabled: Boolean? = null,
    val message: String? = null,
)

/**
 * WebSocket / REST 共通のJSONシリアライザ。
 */
object RemoteProtocolJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun parseClientMessage(raw: String): ClientMessage? {
        return runCatching { json.decodeFromString<ClientMessage>(raw) }.getOrNull()
    }

    fun encodeServerMessage(message: ServerMessage): String {
        return json.encodeToString(message)
    }
}
