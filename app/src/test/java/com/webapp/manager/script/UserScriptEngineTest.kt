package com.webapp.manager.script

import org.junit.Assert.assertEquals
import org.junit.Test

class UserScriptEngineTest {
    @Test
    fun metadataParsesRequiresAndRunAt() {
        val metadata = parseMetadata(
            """
                // ==UserScript==
                // @require https://cdn.example.com/one.js
                // @require https://cdn.example.com/two.js
                // @run-at document-start
                // ==/UserScript==
            """.trimIndent(),
        )
        assertEquals(listOf("https://cdn.example.com/one.js", "https://cdn.example.com/two.js"), metadata.requires)
        assertEquals("document-start", metadata.runAt)
    }


    @Test
    fun repairsUtf8TextThatWasDecodedAsChineseLegacyEncoding() {
        val original = "抖音优化：移动端设置`);"
        val mojibake = String(original.toByteArray(Charsets.UTF_8), java.nio.charset.Charset.forName("GB18030"))
        assertEquals(original, repairMojibake(mojibake))
    }
}
