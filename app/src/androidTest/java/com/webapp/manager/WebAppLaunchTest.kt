package com.webapp.manager

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.WebViewCompat
import com.webapp.manager.data.WebAppConfigTransfer
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.webview.BrowserProfiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WebAppLaunchTest {
    private val app = ApplicationProvider.getApplicationContext<WebAppManagerApplication>()
    private val id = UUID.randomUUID().toString()
    private val config = WebAppEntity(id, "Launch", "https://127.0.0.1:1/", "", 100, false,
        "#123456", "#000000", listOf(ScriptConfig("id", "Test", "void 0")), "", 1)

    @Test fun configRoundTripOnAndroid() {
        val file = File.createTempFile("config", ".json", app.cacheDir)
        try {
            val transfer = WebAppConfigTransfer(app.contentResolver)
            transfer.export(config, Uri.fromFile(file))
            val copy = transfer.import(Uri.fromFile(file))
            assertNotEquals(config.id, copy.id)
            assertEquals(config.url, copy.url)
            assertEquals(config.scripts.single().copy(enabled = false), copy.scripts.single())
        } finally {
            file.delete()
        }
    }

    @Test fun launchesWebViewFromStoredConfig() = verifyLaunch(false)

    @Test fun isolatedAppNeverFallsBackToSharedProfile() = verifyLaunch(true)

    private fun verifyLaunch(isolated: Boolean) {
        val record = config.copy(isolatedProfile = isolated)
        runBlocking { app.repository.save(record) }
        val intent = Intent(app, WebAppActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            .putExtra(WebAppActivity.EXTRA_APP_ID, id)
        try {
            ActivityScenario.launch<WebAppActivity>(intent).use { scenario ->
                val expectRejection = isolated && !BrowserProfiles.supported()
                for (attempt in 1..80) {
                    if (scenario.state == Lifecycle.State.DESTROYED) {
                        assertTrue("Normal launch closed unexpectedly", expectRejection)
                        return
                    }
                    var ready = false
                    if (!expectRejection) scenario.onActivity { activity ->
                        val root = activity.findViewById<ViewGroup>(android.R.id.content)
                        val view = root.descendants.filterIsInstance<WebView>().firstOrNull()
                        if (view != null && view.width > 0 && view.height > 0) {
                            if (isolated) assertEquals("webapp_$id", WebViewCompat.getProfile(view).name)
                            ready = true
                        }
                    }
                    if (ready) return
                    Thread.sleep(100)
                }
                fail("Unexpected launch state: ${scenario.state}, isolated=$isolated")
            }
        } finally {
            runBlocking { app.repository.delete(record) }
        }
    }
}
