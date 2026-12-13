package com.webapp.manager.webview

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.util.Log
import android.webkit.CookieManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.script.PreparedScripts

class WebViewManager(private val injector: ScriptInjector = ScriptInjector()) {
    @SuppressLint("SetJavaScriptEnabled")
    fun configure(
        webView: WebView,
        app: WebAppEntity,
        scripts: PreparedScripts,
        onTitleChanged: (String?) -> Unit = {},
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = app.userAgent.ifBlank { userAgentString }
            textZoom = 100
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = false
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        val earlyInjection = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        if (earlyInjection) installDocumentStartScripts(webView, app, scripts)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) { onTitleChanged(title) }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d(
                    "WebAppConsole",
                    "${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})",
                )
                return super.onConsoleMessage(consoleMessage)
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (!earlyInjection) {
                    view.evaluateJavascript(buildBrowserZoomScript(app.zoom), null)
                    injector.inject(view, scripts.documentStart)
                }
                injector.inject(view, scripts.documentEnd)
                view.evaluateJavascript(
                    "JSON.stringify({innerWidth:innerWidth,clientWidth:document.documentElement.clientWidth,visualWidth:visualViewport&&visualViewport.width,visualScale:visualViewport&&visualViewport.scale,cssZoom:getComputedStyle(document.documentElement).zoom})",
                ) { metrics -> Log.d("WebAppZoom", metrics) }
                CookieManager.getInstance().flush()
            }
        }
        webView.setInitialScale(100)
    }

    private fun installDocumentStartScripts(webView: WebView, app: WebAppEntity, scripts: PreparedScripts) {
        WebViewCompat.addDocumentStartJavaScript(webView, buildBrowserZoomScript(app.zoom), setOf("*"))
        scripts.documentStart.forEach { script ->
            WebViewCompat.addDocumentStartJavaScript(webView, buildInjectionScript(script), setOf("*"))
        }
    }
}
