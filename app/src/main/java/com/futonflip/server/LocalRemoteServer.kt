package com.futonflip.server

import com.futonflip.AppConfig
import com.futonflip.model.CommandType
import com.futonflip.model.RemoteProtocolJson
import com.futonflip.model.ServerMessage
import com.futonflip.service.DispatchResult
import com.futonflip.service.GestureDispatcher
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

/**
 * 同一Wi-Fi内のiPhoneリモコンと通信するローカルHTTP / WebSocketサーバー。
 */
class LocalRemoteServer(
    private val port: Int = AppConfig.DEFAULT_SERVER_PORT,
    private val dispatcher: GestureDispatcher,
    private val assetProvider: WebAssetProvider,
    private val onClientCountChanged: (Int) -> Unit = {},
) {
    private var server: EmbeddedServer<*, *>? = null

    fun start() {
        if (server != null) return
        val created = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            configureRemoteRouting(
                dispatcher = dispatcher,
                assetProvider = assetProvider,
                onClientCountChanged = onClientCountChanged,
            )
        }
        created.start(wait = false)
        server = created
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 500L, timeoutMillis = 1500L)
        server = null
        onClientCountChanged(0)
    }
}

/**
 * Ktor ApplicationへHTTP・WebSocketルーティングをインストールする。
 * testApplicationから直接テストできるよう拡張関数として切り出している。
 */
fun Application.configureRemoteRouting(
    dispatcher: GestureDispatcher,
    assetProvider: WebAssetProvider,
    onClientCountChanged: (Int) -> Unit = {},
) {
    val activeClients = AtomicInteger(0)

    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 30.seconds
        maxFrameSize = 64 * 1024L
        masking = false
    }

    routing {
        get("/health") {
            val payload = RemoteProtocolJson.encodeServerMessage(
                ServerMessage(
                    type = "HEALTH",
                    accessibilityEnabled = dispatcher.isEnabled.value,
                ),
            )
            call.respondText(payload, ContentType.Application.Json)
        }

        post("/api/command") {
            val rawBody = call.receiveText()
            val message = RemoteProtocolJson.parseClientMessage(rawBody)
            if (message == null) {
                val errorJson = RemoteProtocolJson.encodeServerMessage(
                    ServerMessage(type = "ERROR", message = "INVALID_COMMAND"),
                )
                call.respondText(
                    errorJson,
                    ContentType.Application.Json,
                    HttpStatusCode.BadRequest,
                )
                return@post
            }

            if (message.type == CommandType.PING) {
                val pongJson = RemoteProtocolJson.encodeServerMessage(
                    ServerMessage(
                        type = "PONG",
                        accessibilityEnabled = dispatcher.isEnabled.value,
                    ),
                )
                call.respondText(pongJson, ContentType.Application.Json)
                return@post
            }

            val result = dispatcher.dispatch(
                command = message.type,
                readingDirection = message.readingDirection,
                dx = message.dx,
                dy = message.dy,
                scrollRatio = message.scrollRatio,
            )
            val (status, response) = mapDispatchResult(message.type, result, dispatcher.isEnabled.value)
            call.respondText(
                RemoteProtocolJson.encodeServerMessage(response),
                ContentType.Application.Json,
                status,
            )
        }

        webSocket("/ws") {
            onClientCountChanged(activeClients.incrementAndGet())
            try {
                send(
                    RemoteProtocolJson.encodeServerMessage(
                        ServerMessage(
                            type = "STATUS",
                            accessibilityEnabled = dispatcher.isEnabled.value,
                        ),
                    ),
                )

                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    val raw = frame.readText()
                    val message = RemoteProtocolJson.parseClientMessage(raw)
                    if (message == null) {
                        send(
                            RemoteProtocolJson.encodeServerMessage(
                                ServerMessage(type = "ERROR", message = "INVALID_COMMAND"),
                            ),
                        )
                        continue
                    }

                    if (message.type == CommandType.PING) {
                        send(
                            RemoteProtocolJson.encodeServerMessage(
                                ServerMessage(
                                    type = "PONG",
                                    accessibilityEnabled = dispatcher.isEnabled.value,
                                ),
                            ),
                        )
                        continue
                    }

                    val result = dispatcher.dispatch(
                        command = message.type,
                        readingDirection = message.readingDirection,
                        dx = message.dx,
                        dy = message.dy,
                        scrollRatio = message.scrollRatio,
                    )
                    // 高頻度なCURSOR_MOVEは成功時ACKを省略して遅延を抑える
                    if (message.type == CommandType.CURSOR_MOVE && result == DispatchResult.DISPATCHED) {
                        continue
                    }
                    val (_, response) = mapDispatchResult(
                        command = message.type,
                        result = result,
                        accessibilityEnabled = dispatcher.isEnabled.value,
                    )
                    send(RemoteProtocolJson.encodeServerMessage(response))
                }
            } finally {
                onClientCountChanged(activeClients.decrementAndGet().coerceAtLeast(0))
            }
        }

        get("/") {
            serveAsset(call, assetProvider, "index.html")
        }

        get("/{path...}") {
            val segments = call.parameters.getAll("path").orEmpty()
            val relativePath = segments.joinToString("/")
            serveAsset(call, assetProvider, relativePath)
        }
    }
}

private suspend fun serveAsset(
    call: io.ktor.server.application.ApplicationCall,
    assetProvider: WebAssetProvider,
    relativePath: String,
) {
    val sanitized = sanitizeAssetPath(relativePath)
    if (sanitized == null) {
        call.respondText("Not Found", status = HttpStatusCode.NotFound)
        return
    }
    val bytes = assetProvider.load(sanitized)
    if (bytes == null) {
        call.respondText("Not Found", status = HttpStatusCode.NotFound)
        return
    }
    call.respondBytes(bytes, contentTypeForPath(sanitized))
}

private fun contentTypeForPath(path: String): ContentType {
    return when {
        path.endsWith(".html", ignoreCase = true) -> ContentType.Text.Html
        path.endsWith(".css", ignoreCase = true) -> ContentType.Text.CSS
        path.endsWith(".js", ignoreCase = true) -> ContentType.Application.JavaScript
        path.endsWith(".json", ignoreCase = true) -> ContentType.Application.Json
        path.endsWith(".svg", ignoreCase = true) -> ContentType.Image.SVG
        path.endsWith(".png", ignoreCase = true) -> ContentType.Image.PNG
        path.endsWith(".ico", ignoreCase = true) -> ContentType.Image.XIcon
        else -> ContentType.Application.OctetStream
    }
}

private fun mapDispatchResult(
    command: CommandType,
    result: DispatchResult,
    accessibilityEnabled: Boolean,
): Pair<HttpStatusCode, ServerMessage> {
    return when (result) {
        DispatchResult.DISPATCHED -> HttpStatusCode.OK to ServerMessage(
            type = "ACK",
            command = command.name,
            accessibilityEnabled = accessibilityEnabled,
        )

        DispatchResult.SERVICE_NOT_ENABLED -> HttpStatusCode.ServiceUnavailable to ServerMessage(
            type = "ERROR",
            command = command.name,
            accessibilityEnabled = false,
            message = "ACCESSIBILITY_NOT_ENABLED",
        )

        DispatchResult.BUSY_OR_COOLDOWN -> HttpStatusCode.TooManyRequests to ServerMessage(
            type = "BUSY",
            command = command.name,
            accessibilityEnabled = accessibilityEnabled,
            message = "GESTURE_IN_PROGRESS",
        )

        DispatchResult.UNSUPPORTED_COMMAND, DispatchResult.FAILED ->
            HttpStatusCode.InternalServerError to ServerMessage(
                type = "ERROR",
                command = command.name,
                accessibilityEnabled = accessibilityEnabled,
                message = result.name,
            )
    }
}
