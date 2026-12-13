package com.webapp.manager.webview

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.core.content.edit
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object BrowserProfiles {
    fun supported() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    fun attach(view: WebView, id: String): CookieManager {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(view, "webapp_$id")
            return WebViewCompat.getProfile(view).cookieManager
        }
        error("WebView 不支持独立登录")
    }

    private fun pending(context: Context) =
        context.getSharedPreferences("pending_profile_deletions", Context.MODE_PRIVATE)

    fun remove(context: Context, id: String) {
        pending(context).edit { putBoolean("webapp_$id", true) }
        retryPending(context)
    }

    // A profile in use cannot be removed until the WebView process restarts.
    fun retryPending(context: Context) {
        val prefs = pending(context)
        if (prefs.all.isEmpty() || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val store = ProfileStore.getInstance()
        for (name in prefs.all.keys) {
            try {
                if (name !in store.allProfileNames || store.deleteProfile(name)) {
                    prefs.edit { remove(name) }
                }
            } catch (_: IllegalStateException) {
                // Keep the request for the next cold start.
            }
        }
    }
}
