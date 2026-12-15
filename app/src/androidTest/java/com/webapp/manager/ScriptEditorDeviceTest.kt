package com.webapp.manager

import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.ui.ScriptEditorDialog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ScriptEditorDeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun longScriptEditsStayBoundedAndSaveInOrder() {
        val source = "a".repeat(1_050_000)
        var saved = ""
        ui.setContent {
            ScriptEditorDialog(ScriptConfig("a", "Long", source), {},
                { _, text, _ -> saved = text })
        }
        ui.onNodeWithText("下一段").performClick()
        ui.onNodeWithText("JavaScript").performTextReplacement("changed")
        ui.onNodeWithText("上一段").performClick()
        ui.onNodeWithText("JavaScript").assertTextContains("a".repeat(4096))
        ui.onNodeWithText("下一段").performClick()
        ui.onNodeWithText("JavaScript").assertTextContains("changed")
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals(source.take(4096) + "changed" + source.drop(8192), saved) }
    }

    @Test fun largePasteKeepsEveryPage() {
        val pasted = "const s = '测试🚀';\r\n".repeat(3500)
        var saved = ""
        ui.setContent {
            ScriptEditorDialog(null, {}, { _, text, _ -> saved = text })
        }
        ui.onNodeWithText("脚本名称").performTextInput("Test")
        ui.onNodeWithText("JavaScript").performTextReplacement(pasted)
        ui.onNodeWithText("上一段").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals(pasted, saved) }
    }

    @Test fun bindUpdateAndRetryWithoutLosingDraft() {
        val link = "https://example.org/test.user.js"
        var saved: List<String>? = null
        ui.setContent {
            ScriptEditorDialog(ScriptConfig("a", "Custom", "old"), {},
                { name, text, url -> saved = listOf(name, text, url) },
                fetch = { if (it == link) "new" else error("链接无效") })
        }
        ui.onNodeWithText("更新").performClick()
        ui.onNodeWithText("脚本来源链接").performTextReplacement("bad")
        ui.onNodeWithText("检查更新").performClick()
        await("链接无效")
        ui.onNodeWithText("脚本来源链接").performTextReplacement(link)
        ui.onNodeWithText("检查更新").performClick()
        await("替换正文")
        assertNull(saved)
        ui.onNodeWithText("替换正文").performClick()
        ui.onNodeWithText("JavaScript").assertTextContains("new")
        ui.onNodeWithText("更新").performClick()
        ui.onNodeWithText("检查更新").performClick()
        await("记住链接")
        ui.onNodeWithText("记住链接").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals(listOf("Custom", "new", link), saved) }
    }

    private fun await(text: String) {
        ui.waitUntil(5000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun launcherHasSeparateLayers() {
        val context = ui.activity
        val icon = context.packageManager.getApplicationIcon(context.packageName) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
    }
}
