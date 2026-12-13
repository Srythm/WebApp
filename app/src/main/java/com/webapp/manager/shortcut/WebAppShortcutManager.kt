package com.webapp.manager.shortcut

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.webapp.manager.R
import com.webapp.manager.WebAppActivity
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.icon.WebAppIconManager

class WebAppShortcutManager(private val context: Context) {
    fun requestPin(app: WebAppEntity): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) return false
        val launchIntent = Intent(context, WebAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "webapp-manager://launch/${app.id}".toUri()
            putExtra(WebAppActivity.EXTRA_APP_ID, app.id)
            flags = Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        }
        val shortcutIcon = WebAppIconManager.loadBitmap(app)?.let(Icon::createWithBitmap)
            ?: Icon.createWithResource(context, R.drawable.ic_launcher)
        val shortcut = ShortcutInfo.Builder(context, "webapp_${app.id}")
            .setShortLabel(app.name.take(10))
            .setLongLabel(app.name)
            .setIcon(shortcutIcon)
            .setIntent(launchIntent)
            .build()
        return manager.requestPinShortcut(shortcut, null)
    }
}
