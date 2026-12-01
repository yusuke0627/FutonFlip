package com.futonflip.server

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WebAssetsTest {

    private fun webAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets/web"),
            File("app/src/main/assets/web"),
        )
        return candidates.first { it.isDirectory }
    }

    @Test
    fun allRequiredWebAssetsExistAndAreNonEmpty() {
        val dir = webAssetsDir()
        val requiredFiles = listOf("index.html", "style.css", "app.js", "manifest.json")
        for (name in requiredFiles) {
            val file = File(dir, name)
            assertTrue("$name should exist", file.isFile)
            assertTrue("$name should not be empty", file.length() > 0L)
        }
    }

    @Test
    fun indexHtmlContainsOledAndPwaMetaTags() {
        val html = File(webAssetsDir(), "index.html").readText()
        assertTrue(html.contains("""content="#000000""""))
        assertTrue(html.contains("""apple-mobile-web-app-capable"""))
        assertTrue(html.contains("""/manifest.json"""))
        assertTrue(html.contains("""/app.js"""))
    }
}
