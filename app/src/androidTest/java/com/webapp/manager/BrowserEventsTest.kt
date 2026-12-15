package com.webapp.manager

import android.content.Intent
import android.net.Uri
import com.webapp.manager.webview.httpsOrigin
import com.webapp.manager.webview.externalAction
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.descendants
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.model.ScriptConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.io.ByteArrayOutputStream
import com.webapp.manager.webview.prepareBlob
import com.webapp.manager.webview.copyBlob
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BrowserEventsTest {
    private lateinit var host: ActivityScenario<WebAppActivity>
    private lateinit var web: WebView

    private fun page(immersive: Boolean, script: String, scripts: List<ScriptConfig> = emptyList(), test: () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<WebAppManagerApplication>()
        val config = WebAppEntity(UUID.randomUUID().toString(), "Test", "https://127.0.0.1:1/", "", 100,
            immersive, "#112233", "#112233", scripts, "", 0)
        runBlocking { app.repository.save(config) }
        try {
            val intent = Intent(app, WebAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(WebAppActivity.EXTRA_APP_ID, config.id)
            ActivityScenario.launch<WebAppActivity>(intent).use {
                host = it
                for (i in 1..80) {
                    host.onActivity { a ->
                        val root = a.findViewById<ViewGroup>(android.R.id.content)
                        root.descendants.filterIsInstance<WebView>().firstOrNull()?.let { v -> web = v }
                    }
                    if (::web.isInitialized && web.width > 0) break
                    Thread.sleep(100)
                }
                host.onActivity {
                    web.loadDataWithBaseURL("https://probe.invalid/", """
                        <!doctype html><meta name="viewport" content="width=device-width">
                        <body style="margin:0"><button style="width:100vw;height:100vh">Test</button>
                        <script>$script</script>
                    """.trimIndent(), "text/html", "utf-8", null)
                }
                waitFor("!!document.querySelector('button') && document.readyState==='complete'")
                Thread.sleep(350)
                test()
            }
        } finally {
            runBlocking { app.repository.delete(config) }
        }
    }

    private fun js(code: String): String? {
        val results = ArrayBlockingQueue<String>(1)
        host.onActivity { web.evaluateJavascript(code) { results.offer(it ?: "null") } }
        return results.poll(2, TimeUnit.SECONDS)
    }

    private fun waitFor(condition: String) {
        repeat(50) {
            if (js(condition) == "true") return
            Thread.sleep(100)
        }
        fail("Timed out: $condition. " + js("[location.href,document.fullscreenEnabled,!!document.fullscreenElement,window.events]"))
    }

    private fun click() = host.onActivity {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, web.width / 2f, web.height / 2f, 0)
            web.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test fun routeMatchingAndValueListeners() = page(false, "window.calls=[];", listOf(
        ScriptConfig("route", "Route", """
            // ==UserScript==
            // @match https://probe.invalid/matching/*
            // ==/UserScript==
            GM_deleteValue('item');
            const id = GM_addValueChangeListener('item', (k, old, value, remote)=>calls.push([k,old,value,remote]));
            GM_setValue('item', 1); GM_setValue('item', 2);
            GM_removeValueChangeListener(id); GM_setValue('item', 3);
        """.trimIndent()),
    )) {
        assertEquals("[]", js("calls"))
        js("history.pushState({},'', '/matching/page')")
        waitFor("calls.length === 2")
        js("history.replaceState({},'', '/matching/page2')")
        assertEquals("""[["item",null,1,false],["item",1,2,false]]""", js("calls"))
    }

    @Test fun blobDownloadCrossesChunkBoundary() = page(false, """
        window.testBlob = URL.createObjectURL(new Blob(['A'.repeat(220000)+'B']));
    """) {
        val url = js("testBlob")!!.trim('"')
        var key = ""
        host.onActivity { key = prepareBlob(web, url) }
        val output = ByteArrayOutputStream()
        runBlocking { copyBlob(web, key, output) }
        assertEquals("A".repeat(220000) + "B", output.toString("UTF-8"))
    }

    @Test fun popupCanOpenAndClose() = page(false, """
        document.querySelector('button').onclick=()=>window.child=window.open('about:blank','_blank');
    """) {
        click()
        waitFor("!!window.child && !child.closed")
        js("child.close();void 0")
        waitFor("child.closed")
        assertEquals("true", js("!!document.querySelector('button')"))
    }

    @Test fun permissionAndExternalIntentBoundaries() {
        assertNull(httpsOrigin("http://example.org/"))
        assertNull(httpsOrigin("https://user@example.org/"))
        assertEquals("https://site.invalid:8443", httpsOrigin("https://site.invalid:8443/path"))
        assertNull(externalAction(Uri.parse("file:///tmp/app")))
        assertNull(externalAction(Uri.parse("javascript:void(0)")))
        assertEquals(Intent.ACTION_DIAL, externalAction(Uri.parse("tel:123"))?.action)
        val link = externalAction(Uri.parse("intent://test/#Intent;scheme=weixin;S.test=ignored;end"))
        assertNotNull(link)
        assertNull(link?.extras)
        assertNull(link?.component)
    }

    @Test fun fullscreenAndBack() = verifyFullscreen(false)
    @Test fun fullscreenAndBackFromImmersive() = verifyFullscreen(true)

    private fun verifyFullscreen(immersive: Boolean) = page(immersive, """
        window.events=[];
        document.onfullscreenchange=()=>events.push(!!document.fullscreenElement);
        document.querySelector('button').onclick=()=>document.documentElement.requestFullscreen().catch(e=>events.push(e.message));
    """) {
        repeat(2) { i ->
            click()
            waitFor("!!document.fullscreenElement")
            Thread.sleep(450)
            if (i == 0) host.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            else js("document.exitFullscreen();void 0")
            waitFor("!document.fullscreenElement && events.length===${(i+1)*2}")
            Thread.sleep(450)
            host.onActivity {
                val insets = requireNotNull(ViewCompat.getRootWindowInsets(web))
                assertTrue(insets.isVisible(WindowInsetsCompat.Type.statusBars()))
                assertEquals(if (immersive) 0 else insets.getInsets(WindowInsetsCompat.Type.statusBars()).top, web.top)
            }
        }
        assertEquals("[true,false,true,false]", js("events"))
    }
}
