package com.webapp.manager.data

import com.webapp.manager.model.ScriptConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    @Test
    fun scriptsRoundTripPreservesContentAndOrder() {
        val scripts = listOf(
            ScriptConfig("second", "Second", "console.log('two')", enabled = false, order = 1),
            ScriptConfig("first", "First", "alert(\"one\")", enabled = true, order = 0),
            ScriptConfig("remote", "Remote", "void 0", order = 2, sourceUrl = "https://example.com/a.user.js"),
        )
        val converters = Converters()
        assertEquals(scripts.sortedBy { it.order }, converters.jsonToScripts(converters.scriptsToJson(scripts)))
    }
}
