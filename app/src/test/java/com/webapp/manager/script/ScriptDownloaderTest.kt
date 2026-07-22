package com.webapp.manager.script

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptDownloaderTest {
    @Test
    fun extractsNameFromUserscriptHeader() {
        assertEquals("网页优化", extractScriptName("// ==UserScript==\n// @name 网页优化\n// ==/UserScript=="))
    }
}
