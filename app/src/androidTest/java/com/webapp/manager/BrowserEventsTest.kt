package com.webapp.manager

import android.content.Intent
import android.net.Uri
import android.app.Activity
import android.app.Instrumentation
import androidx.test.platform.app.InstrumentationRegistry
import com.webapp.manager.webview.httpsOrigin
import com.webapp.manager.webview.externalAction
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.PermissionRequest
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

    private fun page(immersive: Boolean, script: String, scripts: List<ScriptConfig> = emptyList(),
                     useHttps: Boolean = false, test: () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<WebAppManagerApplication>()
        val config = WebAppEntity(UUID.randomUUID().toString(), "Test", "https://127.0.0.1:44444/", "", 100,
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
                    val html = """
                        <!doctype html><meta name="viewport" content="width=device-width">
                        <body style="margin:0"><button style="width:100vw;height:100vh">Test</button>
                        <script>$script</script>
                    """.trimIndent()
                    if (useHttps) {
                        // loadDataWithBaseURL can expose a data: URL to Android on older WebViews.
                        // Serve an actual HTTPS navigation locally for native origin checks.
                        web.webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                                WebResourceResponse("text/html", "utf-8", html.byteInputStream())
                        }
                        web.loadUrl(config.url + "fixture")
                    } else web.loadDataWithBaseURL("https://probe.invalid/", html, "text/html", "utf-8", null)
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

    private fun expectDocumentIntent(action: String, multiple: Boolean = false) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val launched = ArrayBlockingQueue<Intent>(2)
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != action) return null
                launched.offer(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        inst.addMonitor(monitor)
        try {
            repeat(2) {
                click()
                val actual = launched.poll(4, TimeUnit.SECONDS)
                assertNotNull("No $action on attempt $it", actual)
                assertEquals(multiple, actual!!.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
                Thread.sleep(300)
            }
        } finally {
            inst.removeMonitor(monitor)
        }
    }

    @Test fun multipleUploadAndCancellation() = page(false, """
        document.querySelector('button').onclick=()=>{
          const input=document.createElement('input');
          input.type='file';input.multiple=true;document.body.append(input);input.click();
        };
    """) { expectDocumentIntent(Intent.ACTION_OPEN_DOCUMENT, true) }

    @Test fun saveBlobAndCancellation() = page(false, """
        document.querySelector('button').onclick=()=>{
          const link=document.createElement('a');
          link.href=URL.createObjectURL(new Blob(['sample'], {type:'text/plain'}));
          link.download='example.txt';document.body.append(link);link.click();
        };
    """) { expectDocumentIntent(Intent.ACTION_CREATE_DOCUMENT) }

    @Test fun popupCanOpenAndClose() = page(false, """
        document.querySelector('button').onclick=()=>window.child=window.open('about:blank','_blank');
    """) {
        click()
        waitFor("!!window.child && !child.closed")
        js("child.close();void 0")
        waitFor("child.closed")
        assertEquals("true", js("!!document.querySelector('button')"))
    }

    @Test fun crossOriginAndUnsupportedResourcesAreDenied() = page(false, "") {
        host.onActivity {
            fun rejected(origin: String, type: String) {
                var denied = false
                val request = object : PermissionRequest() {
                    override fun getOrigin() = Uri.parse(origin)
                    override fun getResources() = arrayOf(type)
                    override fun grant(resources: Array<out String>) = fail("Unexpected grant")
                    override fun deny() { denied = true }
                }
                web.webChromeClient!!.onPermissionRequest(request)
                assertTrue(denied)
            }
            rejected("https://other.invalid", PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            rejected("https://probe.invalid", "unknown")
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun pageToolsCanBeOpened() = page(false, "", useHttps = true) {
        val inst = InstrumentationRegistry.getInstrumentation()
        host.onActivity {
            assertEquals("https://127.0.0.1:44444/fixture", web.url)
            assertTrue(web.performLongClick())
        }
        var labels = listOf<String>()
        val found = (1..40).any {
            Thread.sleep(100)
            host.onActivity {
                labels = android.view.inspector.WindowInspector.getGlobalWindowViews()
                    .filterIsInstance<ViewGroup>()
                    .flatMap { it.descendants.filterIsInstance<android.widget.TextView>().map { v -> v.text.toString() } }
            }
            "分享链接" in labels && "打印或保存为 PDF" in labels
        }
        assertTrue("网页工具未显示 $labels", found)
        inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    @Test fun notificationRequestRequiresSiteApproval() = page(false, """
        document.querySelector('button').onclick=async()=>window.decision=await Notification.requestPermission();
    """, useHttps = true) {
        org.junit.Assume.assumeTrue(androidx.webkit.WebViewFeature.isFeatureSupported(
            androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER) &&
            androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
        assertEquals("true", js("typeof window.wamNotifications === 'object'"))
        click()
        var denied = false
        for (i in 1..40) {
            Thread.sleep(100)
            host.onActivity {
                val button = android.view.inspector.WindowInspector.getGlobalWindowViews()
                    .filterIsInstance<ViewGroup>()
                    .flatMap { it.descendants.filterIsInstance<android.widget.Button>() }
                    .firstOrNull { it.text == "拒绝" }
                if (button != null) denied = button.performClick()
            }
            if (denied) break
        }
        assertTrue("Expected a site permission dialog: " + js("[window.decision,Notification.permission,location.origin]"), denied)
        waitFor("window.decision==='denied' && Notification.permission==='denied'")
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

    private fun hasScreenRequest(activity: Activity): Boolean {
        val root = activity.window.decorView as ViewGroup
        return root.descendants.any { it.keepScreenOn && it.isShown } ||
            activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
    }

    private fun assertScreenRequest(label: String, expected: Boolean) {
        for (attempt in 1..30) {
            var actual = false
            host.onActivity { actual = hasScreenRequest(it) }
            if (actual == expected) return
            Thread.sleep(100)
        }
        fail("Screen request at $label should be $expected")
    }

    @Test fun rapidFullscreenSessionsRespectExistingRequests() = page(false, "") {
        host.onActivity { activity ->
            val chrome = requireNotNull(web.webChromeClient)
            val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            activity.window.addFlags(flag)
            try {
                repeat(4) {
                    val surface = android.widget.FrameLayout(activity)
                    chrome.onShowCustomView(surface) { chrome.onHideCustomView() }
                    activity.onBackPressedDispatcher.onBackPressed()
                    assertNull(surface.parent)
                    assertTrue(activity.window.attributes.flags and flag != 0)
                }
            } finally {
                activity.window.clearFlags(flag)
            }
            val surface = android.widget.FrameLayout(activity)
            val player = android.view.View(activity).apply { keepScreenOn = true }
            surface.addView(player)
            chrome.onShowCustomView(surface) { chrome.onHideCustomView() }
            chrome.onHideCustomView()
            assertTrue(hasScreenRequest(activity))
            player.keepScreenOn = false
        }
        assertScreenRequest("detached player released", false)
    }

    // Generate a local WebM clip so the test exercises a real decoder without relying on a website.
    @Test fun fullscreenPlayback() = page(false, """
        const canvas=document.createElement('canvas');
        canvas.width=240; canvas.height=320;
        const ctx=canvas.getContext('2d');
        const stream=canvas.captureStream(15);
        const rec=new MediaRecorder(stream, {mimeType:'video/webm;codecs=vp8'});
        const clip=document.createElement('video');
        clip.style.cssText='position:fixed;inset:0;width:100%;height:100%;pointer-events:none';
        clip.loop=true; clip.muted=true; document.body.appendChild(clip);
        rec.ondataavailable=e=>{ clip.src=URL.createObjectURL(e.data); };
        rec.start();
        let frame=0;
        const tick=setInterval(()=>{
          ctx.fillStyle='hsl('+(frame*20)+',70%,50%)'; ctx.fillRect(0,0,240,320);
          if (++frame==20) { clearInterval(tick); rec.stop(); }
        },70);
        document.querySelector('button').onclick=()=>{
          if (clip.paused) clip.play();
          else document.documentElement.requestFullscreen();
        };
    """) {
        waitFor("clip.readyState>=2")
        click()
        waitFor("!clip.paused && clip.currentTime>0")
        assertScreenRequest("inline", true)
        click()
        waitFor("!!document.fullscreenElement && !clip.paused")
        Thread.sleep(500)
        assertScreenRequest("playing", true)
        js("clip.pause()")
        waitFor("clip.paused")
        assertScreenRequest("paused", false)
        js("clip.play();void 0")
        waitFor("!clip.paused")
        assertScreenRequest("resumed", true)
        js("document.exitFullscreen();void 0")
        waitFor("!document.fullscreenElement")
        Thread.sleep(500)
        assertScreenRequest("inlineAgain", true)
        js("clip.pause()")
        assertScreenRequest("pausedAgain", false)
        js("clip.play();void 0")
        assertScreenRequest("restarted", true)
        click()
        waitFor("!!document.fullscreenElement")
        js("clip.loop=false;void 0")
        waitFor("clip.ended")
        assertScreenRequest("ended", false)
        js("document.exitFullscreen();void 0")
        waitFor("!document.fullscreenElement")
        assertScreenRequest("exit", false)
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
            host.onActivity {
                val insets = requireNotNull(ViewCompat.getRootWindowInsets(web))
                assertFalse(insets.isVisible(WindowInsetsCompat.Type.statusBars()))
                assertFalse(hasScreenRequest(it))
            }
            if (i == 0) host.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            else js("document.exitFullscreen();void 0")
            waitFor("!document.fullscreenElement && events.length===${(i+1)*2}")
            Thread.sleep(450)
            host.onActivity {
                val insets = requireNotNull(ViewCompat.getRootWindowInsets(web))
                assertTrue(insets.isVisible(WindowInsetsCompat.Type.statusBars()))
                assertEquals(if (immersive) 0 else insets.getInsets(WindowInsetsCompat.Type.statusBars()).top, web.top)
                assertFalse(hasScreenRequest(it))
            }
        }
        assertEquals("[true,false,true,false]", js("events"))
    }
}
