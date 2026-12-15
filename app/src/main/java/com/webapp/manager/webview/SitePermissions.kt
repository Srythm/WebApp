package com.webapp.manager.webview

import android.Manifest.permission.*
import android.app.AlertDialog
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

internal fun httpsOrigin(url: String?): String? {
    val uri = url?.let(Uri::parse) ?: return null
    if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return null
    return "https://" + uri.host!!.lowercase() + if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
}

internal class SitePermissions(private val activity: ComponentActivity) {
    private class Pending(
        val owner: WebView, val token: Any, val origin: String,
        val reply: (Boolean) -> Unit,
    )
    private var pending: Pending? = null
    private var dialog: AlertDialog? = null
    private var requesting = false
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        requesting = false
        resolve(it.isNotEmpty() && it.values.all { allowed -> allowed })
    }

    fun media(view: WebView, request: PermissionRequest) {
        val options = mapOf(
            PermissionRequest.RESOURCE_VIDEO_CAPTURE to (CAMERA to "摄像头"),
            PermissionRequest.RESOURCE_AUDIO_CAPTURE to (RECORD_AUDIO to "麦克风"),
        )
        val required = request.resources.mapNotNull { options[it] }
        if (required.isEmpty() || required.size != request.resources.size) {
            request.deny()
            return
        }
        ask(view, request, request.origin.toString(), required) { allowed ->
            if (allowed) request.grant(request.resources) else request.deny()
        }
    }

    fun location(view: WebView, origin: String, callback: GeolocationPermissions.Callback) {
        ask(view, callback, origin, listOf(ACCESS_COARSE_LOCATION to "大致位置")) {
            callback.invoke(origin, it, false)
        }
    }

    fun notifications(view: WebView, origin: String, reply: (Boolean) -> Unit) {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) POST_NOTIFICATIONS else ""
        ask(view, Any(), origin, listOf(permission to "本页通知"), reply)
    }

    private fun ask(
        view: WebView, token: Any, url: String,
        needs: List<Pair<String, String>>, reply: (Boolean) -> Unit,
    ) {
        val origin = httpsOrigin(url)
        if (origin == null || origin != httpsOrigin(view.url) || pending != null ||
            requesting || !view.isShown || !activity.hasWindowFocus()) {
            reply(false)
            return
        }
        pending = Pending(view, token, origin, reply)
        dialog = AlertDialog.Builder(activity)
            .setTitle("网站请求权限")
            .setMessage("$origin\n\n允许本次使用${needs.joinToString("、") { it.second }}？")
            .setNegativeButton("拒绝") { _, _ -> resolve(false) }
            .setOnCancelListener { resolve(false) }
            .setPositiveButton("本次允许") { _, _ ->
                if (needs.first().first.isEmpty()) {
                    resolve(true)
                } else {
                    requesting = true
                    launcher.launch(needs.map { it.first }.toTypedArray())
                }
            }.show()
    }

    fun canceled(token: Any) {
        if (pending?.token === token) clear()
    }

    fun cancelLocation(view: WebView) {
        if (pending?.owner === view && pending?.token is GeolocationPermissions.Callback) clear()
    }

    fun cancel(view: WebView) {
        if (pending?.owner === view) resolve(false)
    }

    private fun clear() {
        pending = null
        dialog?.dismiss()
        dialog = null
    }

    private fun resolve(granted: Boolean) {
        val item = pending ?: return
        clear()
        item.reply(granted && item.owner.isShown && httpsOrigin(item.owner.url) == item.origin)
    }
}
