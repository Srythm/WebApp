package com.webapp.manager.webview

import android.view.View
import android.view.Window
import android.view.WindowManager
import android.webkit.WebChromeClient.CustomViewCallback
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout

internal class FullscreenSession(private val window: Window, private val root: FrameLayout) {
    private val bars = WindowCompat.getInsetsController(window, window.decorView)
    private var previousBehavior = 0
    private var owner: WebView? = null
    private var custom: View? = null
    private var callback: CustomViewCallback? = null
    val active get() = custom != null

    fun show(web: WebView, view: View, exit: CustomViewCallback) {
        if (active || view.parent != null) {
            exit.onCustomViewHidden()
            return
        }
        owner = web
        custom = view
        callback = exit
        previousBehavior = bars.systemBarsBehavior
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web.visibility = View.INVISIBLE
        // Older Chromium waits for a viewport resize before resolving requestFullscreen.
        val sameSize = web.height == root.height && web.width == root.width
        root.addView(view, FrameLayout.LayoutParams(-1, if (sameSize) (root.height - 8).coerceAtLeast(1) else -1))
        if (sameSize) view.doOnLayout {
            view.postOnAnimation {
                if (custom === view) view.layoutParams = view.layoutParams.apply { height = -1 }
            }
        }
        view.requestFocus()
    }

    fun exit(): Boolean {
        if (!active) return false
        val exit = callback
        callback = null
        exit?.onCustomViewHidden()
        hide()
        return true
    }

    fun hide() {
        val view = custom ?: return
        custom = null
        callback = null
        root.removeView(view)
        owner?.visibility = View.VISIBLE
        owner?.requestFocus()
        owner = null
        bars.systemBarsBehavior = previousBehavior
        bars.show(WindowInsetsCompat.Type.systemBars())
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root.requestApplyInsets()
    }
}
