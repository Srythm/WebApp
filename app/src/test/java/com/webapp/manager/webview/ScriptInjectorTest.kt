package com.webapp.manager.webview

import com.webapp.manager.model.ScriptConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptInjectorTest {
    @Test
    fun injectionIsPlainJavaScriptAndKeepsUserCode() {
        val generated = buildInjectionScript(
            ScriptConfig("id", "Test script", "document.body.dataset.injected = 'yes';"),
        )

        assertFalse(generated.startsWith("javascript:"))
        assertTrue(generated.contains("document.body.dataset.injected = 'yes';"))
        assertTrue(generated.contains(".call(window)"))
    }

    @Test
    fun browserZoomAdjustsViewportForResponsiveReflow() {
        val generated = buildBrowserZoomScript(75)
        assertTrue(generated.contains("originalScale") && generated.contains("* factor"))
        assertTrue(generated.contains("MutationObserver"))
        assertFalse(generated.contains("transform:"))
    }
}
