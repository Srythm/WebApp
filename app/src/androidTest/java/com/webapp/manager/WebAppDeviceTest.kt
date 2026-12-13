package com.webapp.manager

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.WebViewFeature
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.script.UserScriptEngine
import com.webapp.manager.webview.BrowserProfiles
import com.webapp.manager.webview.WebViewManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class WebAppDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun scrollTo(label: String) {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
    }

    private fun awaitName(name: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(name).assertIsDisplayed()
    }

    @Test fun createSearchEditAndDelete() {
        val name = "Smoke-" + UUID.randomUUID().toString().take(6)
        ui.onNodeWithContentDescription("创建网页应用").performClick()
        ui.onNodeWithText("名称").performTextInput(name)
        ui.onNodeWithText("网址").performTextInput("https://127.0.0.1:1/")
        val supported = ui.runOnIdle { BrowserProfiles.supported() }
        Log.i("WebAppDeviceTest", "MULTI_PROFILE=$supported")
        val message = if (supported) "独立登录环境" else "当前 WebView 不支持独立登录。请更新系统 WebView 或关闭此选项。"
        scrollTo(message)
        ui.onNodeWithText(message).assertIsDisplayed()
        scrollTo("保存")
        ui.onNodeWithText("保存").performClick()
        awaitName(name)
        ui.onNode(hasSetTextAction()).performTextInput("missing-$name")
        ui.onNodeWithText("没有匹配的应用").assertIsDisplayed()
        ui.onNodeWithContentDescription("清空搜索").performClick()
        ui.onNode(hasContentDescription("编辑") and hasAnyAncestor(hasAnyDescendant(hasText(name)) and hasClickAction()), useUnmergedTree = true).performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("网页应用配置").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(10_000) { ui.onAllNodes(hasText(name) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("名称").performTextReplacement("Edited-$name")
        scrollTo("保存")
        ui.onNodeWithText("保存").performClick()
        awaitName("Edited-$name")
        ui.onNode(hasContentDescription("更多操作") and hasAnyAncestor(hasAnyDescendant(hasText("Edited-$name")) and hasClickAction()), useUnmergedTree = true).performClick()
        ui.onNodeWithText("删除").performClick()
        ui.onNodeWithText("删除 Edited-$name？").assertIsDisplayed()
        ui.onNodeWithText("删除").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("Edited-$name").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun realWebViewRunsBothStagesAndRespectsScope() {
        val id = UUID.randomUUID().toString()
        val scripts = listOf(
            ScriptConfig("a", "First", """
                // ==UserScript==
                // @run-at document-start
                // ==/UserScript==
                GM_setValue('key', 'A');
                window.first = GM_info.script.name;
            """.trimIndent()),
            ScriptConfig("b", "Second", """
                window.result = [window.first, GM_info.script.name, GM_getValue('key', 'empty')].join(':');
            """.trimIndent(), order = 1),
        )
        val app = WebAppEntity(id, "Test", "https://site.invalid/", "", 100, false,
            "#000000", "#000000", scripts, "", 0)
        val prepared = runBlocking { UserScriptEngine(ui.activity).prepare(id, app.url, scripts, false) }
        val results = LinkedBlockingQueue<String>()
        val view = ui.runOnIdle {
            Log.i("WebAppDeviceTest", "DOCUMENT_START_SCRIPT=" +
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            WebView(ui.activity).also {
                WebViewManager().configure(it, app, prepared, CookieManager.getInstance())
            }
        }
        fun load(url: String): String? {
            ui.runOnIdle {
                view.loadDataWithBaseURL(url, "<html><body>Test</body></html>", "text/html", "utf-8", null)
            }
            repeat(60) {
                Thread.sleep(100)
                ui.runOnIdle {
                    view.evaluateJavascript("document.readyState + '|' + location.origin + '|' + (window.result || '-')") {
                        results.offer(it)
                    }
                }
                val result = results.poll(2, TimeUnit.SECONDS)
                if (result != null && result.contains("complete|" + url.trimEnd('/') + "|") &&
                    (url != app.url || !result.contains("|-"))) return result
            }
            return null
        }
        try {
            assertEquals("\"complete|https://site.invalid|First:Second:empty\"", load(app.url))
            assertEquals("\"complete|https://other.invalid|-\"", load("https://other.invalid/"))
        } finally {
            ui.runOnIdle { view.destroy() }
        }
    }
}
