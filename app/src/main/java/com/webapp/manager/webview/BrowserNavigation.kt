package com.webapp.manager.webview

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.net.toUri
import android.webkit.*
import android.widget.Toast
import androidx.activity.ComponentActivity

// Build a fresh implicit intent. Do not inherit extras, flags or components from a page.
internal fun externalAction(uri: Uri): Intent? {
    val target = if (uri.scheme == "intent") {
        runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).data }.getOrNull()
    } else uri
    val action = when (target?.scheme?.lowercase()) {
        "tel" -> Intent.ACTION_DIAL
        "sms", "smsto", "mailto" -> Intent.ACTION_SENDTO
        "geo", "market", "weixin", "alipays", "alipay", "baidumap", "androidamap" -> Intent.ACTION_VIEW
        else -> return null
    }
    return Intent(action, target).apply {
        if (action == Intent.ACTION_VIEW) addCategory(Intent.CATEGORY_BROWSABLE)
    }
}

internal class BrowserNavigation(
    private val activity: ComponentActivity,
    private val started: (WebView) -> Unit,
    private val failure: (WebView, String) -> Unit,
    private val lost: (WebView) -> Unit,
) : WebViewClient() {
    var completed: (WebView) -> Unit = {}
    private var prompt: AlertDialog? = null

    fun clear() {
        prompt?.dismiss()
        prompt = null
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        clear()
        started(view)
    }

    override fun onPageFinished(view: WebView, url: String?) = completed(view)

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        if (uri.scheme in listOf("http", "https", "about", "blob", "data", "javascript")) return false
        if (!request.isForMainFrame || !request.hasGesture() || !view.isShown) return true
        val intent = externalAction(uri)
        if (intent == null) {
            Toast.makeText(activity, "不支持此链接类型", Toast.LENGTH_SHORT).show()
            return true
        }
        clear()
        prompt = AlertDialog.Builder(activity).setTitle("打开外部应用？")
            .setMessage("${view.url?.toUri()?.host.orEmpty()} 请求打开 ${intent.data?.scheme} 链接")
            .setNegativeButton("取消", null)
            .setPositiveButton("继续") { _, _ ->
                runCatching { activity.startActivity(intent) }.onFailure {
                    Toast.makeText(activity, "未找到可用的应用", Toast.LENGTH_SHORT).show()
                }
            }.show()
        return true
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) failure(view, "网页加载失败（${error.errorCode}）")
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (request.isForMainFrame && response.statusCode >= 400) failure(view, "HTTP ${response.statusCode}")
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        clear()
        lost(view)
        return true
    }
}
