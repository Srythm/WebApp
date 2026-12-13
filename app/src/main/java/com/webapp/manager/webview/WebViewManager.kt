package com.webapp.manager.webview

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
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
        cookies: CookieManager,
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
        cookies.apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        val earlyInjection = installDocumentStartScripts(webView, app, scripts)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) { onTitleChanged(title) }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (!earlyInjection) {
                    view.evaluateJavascript(buildBrowserZoomScript(app.zoom), null)
                    injector.inject(view, scripts.documentStart)
                }
                injector.inject(view, scripts.documentEnd)
                cookies.flush()
            }
        }
        webView.setInitialScale(100)
    }

    private fun installDocumentStartScripts(webView: WebView, app: WebAppEntity, scripts: PreparedScripts): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        WebViewCompat.addDocumentStartJavaScript(webView, buildBrowserZoomScript(app.zoom), setOf("*"))
        scripts.documentStart.forEach { script ->
            WebViewCompat.addDocumentStartJavaScript(webView, buildInjectionScript(script), setOf("*"))
        }
        return true
    }
}
