package com.webapp.manager

import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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

    @Test fun immersiveContentExtendsBehindVisibleBars() = verifyLaunch(false, immersive = true)

    private fun verifyLaunch(isolated: Boolean, immersive: Boolean = false) {
        val record = config.copy(isolatedProfile = isolated, immersive = immersive)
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
                    if (ready) {
                        // Wait for the window transition before checking the final bar visibility.
                        Thread.sleep(600)
                        scenario.onActivity { activity -> assertBarLayout(activity, immersive) }
                        return
                    }
                    Thread.sleep(100)
                }
                fail("Unexpected launch state: ${scenario.state}, isolated=$isolated")
            }
        } finally {
            runBlocking { app.repository.delete(record) }
        }
    }

    private fun assertBarLayout(activity: WebAppActivity, immersive: Boolean) {
        val decor = activity.window.decorView as ViewGroup
        val view = decor.descendants.filterIsInstance<WebView>().first()
        val insets = requireNotNull(ViewCompat.getRootWindowInsets(decor))
        val status = WindowInsetsCompat.Type.statusBars()
        val navigation = WindowInsetsCompat.Type.navigationBars()
        val system = status or navigation or WindowInsetsCompat.Type.displayCutout()
        val bounds = insets.getInsetsIgnoringVisibility(system)
        val pos = IntArray(2)
        view.getLocationInWindow(pos)
        Log.i("WebAppDeviceTest", "immersive=$immersive, window=${decor.width}x${decor.height}, " +
            "view=${view.width}x${view.height} at ${pos.toList()}, bars=$bounds, " +
            "status=${insets.isVisible(status)}, navigation=${insets.isVisible(navigation)}")
        for (type in listOf(status, navigation)) {
            if (insets.getInsetsIgnoringVisibility(type) != Insets.NONE) {
                assertTrue("System bar $type hidden", insets.isVisible(type))
            }
        }
        val expected = if (immersive) Insets.NONE else bounds
        assertEquals(expected.left, pos[0])
        assertEquals(expected.top, pos[1])
        assertEquals(decor.width - expected.right, pos[0] + view.width)
        assertEquals(decor.height - expected.bottom, pos[1] + view.height)

        // Some emulators render navigation buttons in the host window. Exercise both
        // a bottom navigation bar and an open keyboard without changing device settings.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val root = view.parent as ViewGroup
            val simulated = WindowInsetsCompat.Builder()
                .setInsets(status, Insets.of(0, 42, 0, 0))
                .setInsets(navigation, Insets.of(0, 0, 0, 96))
                .setVisible(status or navigation, true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(root, simulated)
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            assertEquals(if (immersive) 0 else 42, params.topMargin)
            assertEquals(if (immersive) 0 else 96, params.bottomMargin)
            val keyboard = WindowInsetsCompat.Builder(simulated)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 420))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(root, keyboard)
            assertEquals(420, (view.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
            ViewCompat.dispatchApplyWindowInsets(root, insets)
        }
    }
}
