package com.webapp.manager.data

import org.json.JSONObject
import com.webapp.manager.model.ScreenMode
import org.junit.Assert.*
import org.junit.Test

class ConfigTransferTest {
    private fun input() = JSONObject().apply {
        put("format", "webapp-manager-config")
        put("version", 1)
        put("name", "Example")
        put("url", "example.org")
        put("icon", "/private/file")
        put("scripts", """[{"id":"a","name":"test","content":"alert(1)","enabled":true}]""")
    }

    private fun read(json: JSONObject) = decode(json.toString().byteInputStream())

    @Test fun importedScriptsAreDisabledAndPrivatePathsAreIgnored() {
        val app = read(input())
        assertEquals("https://example.org", app.url)
        assertEquals("", app.icon)
        assertFalse(app.scripts.single().enabled)
        val exported = encode(app.copy(icon = "/local/file", isolatedProfile = true))
        assertTrue(decode(exported.inputStream()).isolatedProfile)
        assertFalse(JSONObject(String(exported)).has("icon"))
        assertEquals(app.scripts, decode(exported.inputStream()).scripts)
    }

    @Test fun screenModesRoundTripAndLegacyDefaultsToFullscreen() {
        val legacy = read(input())
        assertEquals(ScreenMode.FULLSCREEN, legacy.screenMode)
        ScreenMode.entries.forEach { mode ->
            assertEquals(mode, decode(encode(legacy.copy(screenMode = mode)).inputStream()).screenMode)
        }
    }

    @Test fun rejectsInvalidData() {
        for (url in listOf("file:///tmp/test", "javascript:alert(1)", "https://", "https://x:99999")) {
            assertThrows(IllegalArgumentException::class.java) { read(input().put("url", url)) }
        }
        assertThrows(IllegalArgumentException::class.java) { read(input().put("zoom", 201)) }
        assertThrows(IllegalArgumentException::class.java) { read(input().put("status_color", "#xyz")) }
        assertThrows(IllegalArgumentException::class.java) { read(input().put("ua", "x".repeat(65536))) }
        assertThrows(org.json.JSONException::class.java) { read(input().put("scripts", "oops")) }
        val badSource = """[{"id":"a","name":"test","content":"void 0","sourceUrl":"file:///tmp/a.js"}]"""
        assertThrows(IllegalArgumentException::class.java) { read(input().put("scripts", badSource)) }
        assertThrows(IllegalArgumentException::class.java) { decode(ByteArray(8388609).inputStream()) }
    }

    @Test fun preservesScriptSourceUrlForUpdates() {
        val source = """[{"id":"a","name":"test","content":"void 0","sourceUrl":"https://example.org/a.user.js"}]"""
        val app = read(input().put("scripts", source))
        assertEquals("https://example.org/a.user.js", app.scripts.single().sourceUrl)
        assertEquals(app.scripts, decode(encode(app).inputStream()).scripts)
    }
}
