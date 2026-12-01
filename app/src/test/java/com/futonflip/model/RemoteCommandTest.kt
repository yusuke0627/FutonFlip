package com.futonflip.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCommandTest {

    @Test
    fun parseValidNextPageWithDefaultDirection() {
        val parsed = RemoteProtocolJson.parseClientMessage("""{"type":"NEXT_PAGE"}""")
        assertEquals(
            ClientMessage(
                type = CommandType.NEXT_PAGE,
                readingDirection = ReadingDirection.LEFT_TO_RIGHT,
            ),
            parsed,
        )
    }

    @Test
    fun parseValidCommandWithRightToLeftDirection() {
        val parsed = RemoteProtocolJson.parseClientMessage(
            """{"type":"PREV_PAGE","readingDirection":"RIGHT_TO_LEFT","extraField":123}""",
        )
        assertEquals(
            ClientMessage(
                type = CommandType.PREV_PAGE,
                readingDirection = ReadingDirection.RIGHT_TO_LEFT,
            ),
            parsed,
        )
    }

    @Test
    fun parseInvalidJsonReturnsNull() {
        assertNull(RemoteProtocolJson.parseClientMessage("""{"type":"UNKNOWN_CMD"}"""))
        assertNull(RemoteProtocolJson.parseClientMessage("not json"))
    }

    @Test
    fun encodeServerMessageOmitsNullFields() {
        val encoded = RemoteProtocolJson.encodeServerMessage(
            ServerMessage(type = "ACK", command = "NEXT_PAGE"),
        )
        assertTrue(encoded.contains(""""type":"ACK""""))
        assertTrue(encoded.contains(""""command":"NEXT_PAGE""""))
        assertTrue(!encoded.contains("accessibilityEnabled"))
    }
}
