package com.webapp.manager.webview

import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.WebChromeClient.CustomViewCallback
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.descendants
import androidx.core.view.doOnLayout

internal class FullscreenSession(
    window: Window,
    private val root: FrameLayout,
    private val actions: PageActions,
) {
    private val requests = ScreenOnRelay()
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
        requests.capture(web, web)
        web.visibility = View.INVISIBLE
        requests.run()
        // Older Chromium waits for a viewport resize before resolving requestFullscreen.
        val sameSize = web.height == root.height && web.width == root.width
        root.addView(view, FrameLayout.LayoutParams(-1, if (sameSize) (root.height - 8).coerceAtLeast(1) else -1))
        if (sameSize) view.doOnLayout {
            view.postOnAnimation {
                if (custom === view) view.layoutParams = view.layoutParams.apply { height = -1 }
            }
        }
        view.requestFocus()
        actions.onFullscreen(web)
    }

    fun exit(): Boolean {
        if (!active) return false
        val exit = callback
        callback = null
        val current = custom
        try {
            exit?.onCustomViewHidden()
        } finally {
            if (custom === current) hide()
        }
        return true
    }

    fun hide(web: WebView? = null) {
        if (web != null && web !== owner) return
        val original = owner ?: return
        val view = custom ?: return
        custom = null
        callback = null
        // WebView can detach the requesting child when its fullscreen container is removed.
        requests.capture(original, view)
        root.removeView(view)
        owner = null
        original.visibility = View.VISIBLE
        original.requestFocus()
        requests.run()
        actions.leaveFullscreen()
        bars.systemBarsBehavior = previousBehavior
        bars.show(WindowInsetsCompat.Type.systemBars())
        root.requestApplyInsets()
    }

    fun reset(web: WebView) {
        hide(web)
        requests.clear(web)
    }

    fun setVisible(visible: Boolean) {
        requests.setVisible(visible)
        actions.setVisible(visible)
    }

    // Chromium can leave its request on the view where playback started. Android
    // ignores it once that view is hidden or detached. Mirror only that request
    // on our content root until Chromium releases it or the source is visible again.
    private inner class ScreenOnRelay : Runnable {
        private val sources = mutableMapOf<View, WebView>()
        private var visible = true

        fun capture(web: WebView, outgoing: View) {
            if (outgoing.keepScreenOn) sources[outgoing] = web
            if (outgoing is ViewGroup) {
                outgoing.descendants.filter { it.keepScreenOn }.forEach { sources[it] = web }
            }
        }

        fun clear(web: WebView) {
            sources.values.removeAll { it === web }
            run()
        }

        fun setVisible(value: Boolean) {
            visible = value
            run()
        }

        override fun run() {
            root.removeCallbacks(this)
            sources.keys.removeAll { !it.keepScreenOn || it.isShown }
            root.keepScreenOn = visible && sources.values.any { it === owner || it.isShown }
            if (visible && sources.isNotEmpty()) root.postDelayed(this, 500)
        }
    }
}
