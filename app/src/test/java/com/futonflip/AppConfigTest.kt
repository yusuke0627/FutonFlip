package com.futonflip

import org.junit.Assert.assertEquals
import org.junit.Test

class AppConfigTest {
    @Test
    fun defaultServerPortIs8080() {
        assertEquals(8080, AppConfig.DEFAULT_SERVER_PORT)
    }
}
