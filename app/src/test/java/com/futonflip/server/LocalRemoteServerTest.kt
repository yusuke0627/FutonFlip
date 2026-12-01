package com.futonflip.server

import com.futonflip.model.CommandType
import com.futonflip.model.ReadingDirection
import com.futonflip.service.DispatchResult
import com.futonflip.service.GestureDispatcher
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRemoteServerTest {

    private class FakeGestureDispatcher(
        enabled: Boolean = true,
        private val nextResult: DispatchResult = DispatchResult.DISPATCHED,
    ) : GestureDispatcher {
        val recordedCommands = mutableListOf<Pair<CommandType, ReadingDirection>>()
        val recordedCursorMoves = mutableListOf<Pair<Float, Float>>()
        val recordedScrollRatios = mutableListOf<Float?>()
        override val isEnabled: StateFlow<Boolean> = MutableStateFlow(enabled)

        override fun dispatch(
            command: CommandType,
            readingDirection: ReadingDirection,
            dx: Float,
            dy: Float,
            scrollRatio: Float?,
        ): DispatchResult {
            recordedCommands.add(command to readingDirection)
            if (command == CommandType.CURSOR_MOVE) {
                recordedCursorMoves.add(dx to dy)
            }
            if (command == CommandType.SCROLL_DOWN || command == CommandType.SCROLL_UP) {
                recordedScrollRatios.add(scrollRatio)
            }
            return if (isEnabled.value) nextResult else DispatchResult.SERVICE_NOT_ENABLED
        }
    }

    private val testAssets = WebAssetProvider { path ->
        when (path) {
            "index.html" -> "<html><body>FutonFlip Remote</body></html>".toByteArray()
            "app.js" -> "console.log('ready');".toByteArray()
            else -> null
        }
    }

    @Test
    fun healthEndpointReportsAccessibilityStatus() = testApplication {
        val dispatcher = FakeGestureDispatcher(enabled = true)
        application {
            configureRemoteRouting(dispatcher = dispatcher, assetProvider = testAssets)
        }

        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains(""""type":"HEALTH""""))
        assertTrue(response.bodyAsText().contains(""""accessibilityEnabled":true"""))
    }

    @Test
    fun staticAssetsServedAndTraversalBlocked() = testApplication {
        val dispatcher = FakeGestureDispatcher()
        application {
            configureRemoteRouting(dispatcher = dispatcher, assetProvider = testAssets)
        }

        val indexRes = client.get("/")
        assertEquals(HttpStatusCode.OK, indexRes.status)
        assertTrue(indexRes.bodyAsText().contains("FutonFlip Remote"))

        val jsRes = client.get("/app.js")
        assertEquals(HttpStatusCode.OK, jsRes.status)
        assertTrue(jsRes.bodyAsText().contains("console.log"))

        val missingRes = client.get("/missing.js")
        assertEquals(HttpStatusCode.NotFound, missingRes.status)

        assertNull(sanitizeAssetPath("../secret.txt"))
    }

    @Test
    fun restCommandDispatchesAndHandlesErrors() = testApplication {
        val dispatcher = FakeGestureDispatcher(enabled = true)
        application {
            configureRemoteRouting(dispatcher = dispatcher, assetProvider = testAssets)
        }

        val okRes = client.post("/api/command") {
            setBody("""{"type":"NEXT_PAGE","readingDirection":"RIGHT_TO_LEFT"}""")
        }
        assertEquals(HttpStatusCode.OK, okRes.status)
        assertTrue(okRes.bodyAsText().contains(""""type":"ACK""""))
        assertEquals(
            listOf(CommandType.NEXT_PAGE to ReadingDirection.RIGHT_TO_LEFT),
            dispatcher.recordedCommands,
        )

        val badRes = client.post("/api/command") {
            setBody("invalid-json")
        }
        assertEquals(HttpStatusCode.BadRequest, badRes.status)
    }

    @Test
    fun webSocketHandlesStatusPingAndCommandAck() = testApplication {
        val dispatcher = FakeGestureDispatcher(enabled = true)
        val clientCountHistory = mutableListOf<Int>()

        application {
            configureRemoteRouting(
                dispatcher = dispatcher,
                assetProvider = testAssets,
                onClientCountChanged = { clientCountHistory.add(it) },
            )
        }

        val wsClient = createClient {
            install(ClientWebSockets)
        }

        wsClient.webSocket("/ws") {
            val statusFrame = incoming.receive() as Frame.Text
            assertTrue(statusFrame.readText().contains(""""type":"STATUS""""))

            send("""{"type":"PING"}""")
            val pongFrame = incoming.receive() as Frame.Text
            assertTrue(pongFrame.readText().contains(""""type":"PONG""""))

            send("""{"type":"SCROLL_DOWN","scrollRatio":0.18}""")
            val ackFrame = incoming.receive() as Frame.Text
            val ackText = ackFrame.readText()
            assertTrue(ackText.contains(""""type":"ACK""""))
            assertTrue(ackText.contains(""""command":"SCROLL_DOWN""""))

            send("""{"type":"CURSOR_MOVE","dx":12.5,"dy":-8.0}""")
            send("""{"type":"CURSOR_CLICK"}""")
            val clickAck = (incoming.receive() as Frame.Text).readText()
            assertTrue(clickAck.contains(""""type":"ACK""""))
            assertTrue(clickAck.contains(""""command":"CURSOR_CLICK""""))
        }

        assertEquals(
            listOf(
                CommandType.SCROLL_DOWN to ReadingDirection.LEFT_TO_RIGHT,
                CommandType.CURSOR_MOVE to ReadingDirection.LEFT_TO_RIGHT,
                CommandType.CURSOR_CLICK to ReadingDirection.LEFT_TO_RIGHT,
            ),
            dispatcher.recordedCommands,
        )
        assertEquals(listOf(12.5f to -8.0f), dispatcher.recordedCursorMoves)
        assertEquals(listOf(0.18f), dispatcher.recordedScrollRatios)
        assertTrue(clientCountHistory.contains(1))
        assertEquals(0, clientCountHistory.last())
    }
}
