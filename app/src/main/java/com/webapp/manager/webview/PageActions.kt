package com.webapp.manager.webview

import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import androidx.core.net.toUri
import android.print.PrintManager
import android.webkit.WebView
import android.widget.Toast

internal class PageActions(private val activity: Activity) {
    private var backgroundWeb: WebView? = null
    private var videoOwner: WebView? = null
    private var monitor: VideoMonitor? = null
    private var visible = true
    private var playing = false
    private var savedOrientation: Int? = null
    private val pipSupported = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun install(web: WebView) {
        web.setOnLongClickListener {
            if (web.hitTestResult.type != WebView.HitTestResult.UNKNOWN_TYPE) false
            else { show(web); true }
        }
    }

    fun show(web: WebView) {
        val url = web.url ?: return
        val address = url.toUri()
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (address.scheme in listOf("http", "https")) actions += "分享链接" to {
            val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
            activity.startActivity(Intent.createChooser(intent, "分享链接"))
        }
        actions += "打印或保存为 PDF" to {
            val name = web.title?.takeIf { it.isNotBlank() } ?: "网页"
            activity.getSystemService(PrintManager::class.java).print(name, web.createPrintDocumentAdapter(name), null)
            Unit
        }
        if (pipSupported) actions += "画中画" to { enterPip() }
        actions += (if (backgroundWeb === web) "关闭后台播放" else "允许此页后台播放") to {
            backgroundWeb = if (backgroundWeb === web) null else web
        }
        actions += "刷新网页" to { web.reload() }
        AlertDialog.Builder(activity).setTitle(address.host ?: "网页工具")
            .setItems(actions.map { it.first }.toTypedArray()) { _, index ->
                if (web.isAttachedToWindow && web.url == url) {
                    runCatching { actions[index].second() }.onFailure { toast("当前设备无法执行此操作") }
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    private fun pipParams(auto: Boolean): PictureInPictureParams {
        val rect = Rect()
        activity.window.decorView.getGlobalVisibleRect(rect)
        return PictureInPictureParams.Builder().apply {
            if (!rect.isEmpty) setSourceRectHint(rect)
            if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(auto)
        }.build()
    }

    private fun setPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        if (Build.VERSION.SDK_INT >= 31 && pipSupported && !activity.isDestroyed) {
            runCatching { activity.setPictureInPictureParams(pipParams(value)) }
        }
    }

    private fun enterPip() {
        if (activity.isInPictureInPictureMode || !pipSupported) return
        if (!runCatching { activity.enterPictureInPictureMode(pipParams(playing)) }
                .getOrDefault(false)) toast("系统未允许画中画")
    }

    fun onFullscreen(web: WebView) {
        videoOwner = web
        watchVideo()
    }

    fun setVisible(value: Boolean) {
        visible = value
        watchVideo()
    }

    private fun watchVideo() {
        monitor?.cancel()
        monitor = null
        val web = videoOwner ?: return
        if (visible) monitor = VideoMonitor(web).also { web.postDelayed(it, 400) }
    }

    // Only PiP and orientation depend on DOM video detection. Screen wake requests
    // come from Chromium, including for embedded players inaccessible to JS.
    private inner class VideoMonitor(private val web: WebView) : Runnable {
        fun cancel() { web.removeCallbacks(this) }

        override fun run() {
            if (monitor !== this || !web.isAttachedToWindow) return
            web.evaluateJavascript("""
                (() => {
                    const el = document.fullscreenElement;
                    if (!el) return 0;
                    const videos = el.matches('video') ? [el] : el.querySelectorAll('video');
                    for (const video of videos) {
                        if (video.paused || video.ended || video.error) continue;
                        return video.videoWidth > video.videoHeight ? 2 : 1;
                    }
                    return 0;
                })()
            """.trimIndent()) { result ->
                if (monitor !== this) return@evaluateJavascript
                setPlaying(result == "1" || result == "2")
                if (result == "2" && savedOrientation == null && !activity.isInPictureInPictureMode) {
                    savedOrientation = activity.requestedOrientation
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                if (monitor === this) web.postDelayed(this, 1500)
            }
        }
    }

    fun leaveFullscreen() {
        videoOwner = null
        watchVideo()
        setPlaying(false)
        savedOrientation?.let { activity.requestedOrientation = it }
        savedOrientation = null
    }

    fun onLeave() {
        if (Build.VERSION.SDK_INT < 31 && playing && !activity.isFinishing) enterPip()
    }

    fun pause(web: WebView) {
        if (backgroundWeb !== web && !activity.isInPictureInPictureMode) web.onPause()
    }

    fun reset(web: WebView) {
        if (backgroundWeb === web) backgroundWeb = null
    }
}
