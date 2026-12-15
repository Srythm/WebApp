package com.webapp.manager.webview

import android.content.Intent
import androidx.core.net.toUri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resume

internal class WebDownloads(private val activity: ComponentActivity) {
    private data class Transfer(
        val web: WebView, val url: String, val ua: String, val cookies: CookieManager,
        val blob: String? = null,
    )
    private var current: Transfer? = null

    private val save = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        val transfer = current ?: return@registerForActivityResult
        val uri = response.data?.data
        activity.lifecycleScope.launch {
            try {
                if (response.resultCode != android.app.Activity.RESULT_OK || uri?.scheme != "content") return@launch
                message("正在保存，请保持页面打开")
                withContext(Dispatchers.IO) {
                    requireNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        if (transfer.blob != null) copyBlob(transfer.web, transfer.blob, out)
                        else transfer.copyHttp(out)
                    }
                }
                message("下载完成")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message("下载失败，请检查网络或重新打开原页面")
            } finally {
                clear(transfer)
            }
        }
    }

    fun attach(web: WebView, cookies: CookieManager) {
        web.setDownloadListener { url, agent, disposition, mime, _ ->
            if (current != null) return@setDownloadListener message("请先完成当前下载")
            val scheme = url.toUri().scheme?.lowercase()
            if (scheme !in setOf("https","http","blob","data")) return@setDownloadListener message("不支持此下载链接")
            val local = scheme == "blob" || scheme == "data"
            if (local && !url.startsWith("blob:") && !url.startsWith("data:")) return@setDownloadListener
            if (local && url.length > 16 * 1024 * 1024) return@setDownloadListener message("内嵌数据过大")
            val key = if (local) prepareBlob(web, url) else null
            val transfer = Transfer(web, url, agent ?: web.settings.userAgentString, cookies, key)
            current = transfer
            val name = URLUtil.guessFileName(if (local) "https://local.invalid/download" else url, disposition, mime)
                .replace(Regex("""[\\/\p{Cntrl}]"""), "_").takeLast(150)
            try {
                save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = mime?.substringBefore(';')?.takeIf { '/' in it } ?: "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, name)
                })
            } catch (_: RuntimeException) {
                clear(transfer)
                message("未找到文件保存工具")
            }
        }
    }

    private fun clear(transfer: Transfer) {
        current = null
        if (transfer.blob != null && transfer.web.isAttachedToWindow) {
            transfer.web.evaluateJavascript("delete window['${transfer.blob}']", null)
        }
    }

    private suspend fun Transfer.copyHttp(out: OutputStream) {
        var target = URL(url)
        repeat(8) {
            require(target.protocol in setOf("http", "https") && target.userInfo == null)
            val conn = target.openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = false
                conn.setRequestProperty("User-Agent", ua)
                // Resolve cookies for each hop, never forward a previous host's Cookie header.
                cookies.getCookie(target.toString())?.let { conn.setRequestProperty("Cookie", it) }
                when (conn.responseCode) {
                    in 200..299 -> {
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                out.write(buffer, 0, count)
                            }
                        }
                        return
                    }
                    301, 302, 303, 307, 308 -> {
                        val next = URL(target, requireNotNull(conn.getHeaderField("Location")))
                        require(target.protocol != "https" || next.protocol == "https")
                        target = next
                    }
                    else -> error("HTTP ${conn.responseCode}")
                }
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }

    private fun message(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
}

// A short-lived page-side reference, with no JavaScript-to-native file system bridge.
internal fun prepareBlob(web: WebView, url: String): String {
    require(url.startsWith("blob:") || url.startsWith("data:"))
    val key = "__wam_" + UUID.randomUUID().toString()
    web.evaluateJavascript("""
        (() => {
          const state = window['$key'] = {};
          fetch(${JSONObject.quote(url)}).then(r => r.blob()).then(b => state.blob = b)
            .catch(() => state.failed = true);
        })()
    """.trimIndent(), null)
    return key
}

private suspend fun WebView.evalString(source: String) = withContext(Dispatchers.Main) {
    check(isAttachedToWindow)
    suspendCancellableCoroutine<String> { continuation ->
        evaluateJavascript(source) { value -> continuation.resume(value ?: "null") }
    }
}

internal suspend fun copyBlob(web: WebView, key: String, out: OutputStream) {
    // Pull bounded blocks. The destination URI is chosen exclusively by the user.
    var offset = 0L
    while (true) {
        val result = withTimeout(30000) {
            var value: String
            do {
                val json = web.evalString("""
                    (() => {
                      const state = window['$key'];
                      if (!state || state.failed) return 'error';
                      if (!state.blob || state.busy) return 'wait';
                      if (state.data) { const data = state.data; state.data = null; return data; }
                      if ($offset >= state.blob.size) return 'end';
                      state.busy = true;
                      const reader = new FileReader();
                      reader.onload = () => { state.data = reader.result.split(',')[1]; state.busy = false; };
                      reader.onerror = () => state.failed = true;
                      reader.readAsDataURL(state.blob.slice($offset, $offset + 196608));
                      return 'wait';
                    })()
                """.trimIndent())
                value = JSONArray("[$json]").getString(0)
                if (value == "wait") delay(16)
            } while (value == "wait")
            value
        }
        if (result == "end") return
        check(result != "error" && result.length in 1..262144 && result != "null")
        val bytes = Base64.decode(result, Base64.DEFAULT)
        require(bytes.isNotEmpty())
        out.write(bytes)
        offset += bytes.size
    }
}
