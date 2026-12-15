package com.webapp.manager.webview

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.webapp.manager.R
import org.json.JSONObject

/** A foreground-only Notification subset. No push registration or persistent site grants. */
internal class PageNotifications(private val permissions: SitePermissions) {
    private var granted = false
    private var last = 0L
    private var requested = false

    fun reset() {
        granted = false
        requested = false
    }

    fun install(web: WebView, url: String) {
        val origin = httpsOrigin(url) ?: return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val manager = web.context.getSystemService(NotificationManager::class.java)
        val origins = setOf(origin)
        WebViewCompat.addWebMessageListener(web, "wamNotifications", origins) { view, message, source, main, reply ->
            if (!main || !view.isShown || httpsOrigin(source.toString()) != origin ||
                httpsOrigin(view.url) != origin) return@addWebMessageListener
            val data = runCatching { message.data }.getOrNull() ?: return@addWebMessageListener
            if (data == "request") {
                if (requested) {
                    reply.postMessage(if (granted) "granted" else "denied")
                    return@addWebMessageListener
                }
                requested = true
                permissions.notifications(view, origin) { allowed ->
                    granted = allowed && manager.areNotificationsEnabled()
                    if (view.isAttachedToWindow) reply.postMessage(if (granted) "granted" else "denied")
                }
                return@addWebMessageListener
            }
            if (!granted || data.length > 4096 || !view.hasWindowFocus() ||
                SystemClock.elapsedRealtime() - last < 3000) return@addWebMessageListener
            if (Build.VERSION.SDK_INT >= 33 && web.context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return@addWebMessageListener
            val json = runCatching { JSONObject(data) }.getOrNull() ?: return@addWebMessageListener
            last = SystemClock.elapsedRealtime()
            val channel = "web-pages"
            manager.createNotificationChannel(NotificationChannel(channel, "网页通知", NotificationManager.IMPORTANCE_DEFAULT))
            val text = listOf(json.optString("title").take(100), json.optString("body").take(400)).joinToString(" ")
            manager.notify(origin, 1, Notification.Builder(web.context, channel)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(origin).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).build())
        }
        WebViewCompat.addDocumentStartJavaScript(web, """
            (() => {
              if (window !== top || 'Notification' in window || !window.wamNotifications) return;
              const port = window.wamNotifications;
              let state = 'default', pending;
              window.Notification = class Notification {
                static get permission() { return state; }
                static requestPermission(callback) {
                  if (!pending) {
                    if (!navigator.userActivation?.isActive) return Promise.resolve(state);
                    pending = new Promise(resolve => {
                      port.onmessage = e => { state = e.data; resolve(state); };
                      port.postMessage('request');
                    });
                  }
                  if (callback) pending.then(callback);
                  return pending;
                }
                constructor(title, options = {}) {
                  if (state !== 'granted') throw new Error('Notification permission required');
                  port.postMessage(JSON.stringify({title:String(title),body:String(options.body || '')}));
                }
              };
            })();
        """.trimIndent(), origins)
    }
}
