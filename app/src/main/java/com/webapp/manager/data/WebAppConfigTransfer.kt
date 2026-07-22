package com.webapp.manager.data

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONObject
import java.util.UUID

class WebAppConfigTransfer(private val contentResolver: ContentResolver) {
    fun export(webApp: WebAppEntity, destination: Uri) {
        val json = JSONObject().apply {
            put("format", "webapp-manager-config")
            put("version", 1)
            put("name", webApp.name)
            put("url", webApp.url)
            put("ua", webApp.userAgent)
            put("zoom", webApp.zoom)
            put("immersive", webApp.immersive)
            put("status_color", webApp.statusBarColor)
            put("navigation_color", webApp.navigationBarColor)
            put("scripts", Converters().scriptsToJson(webApp.scripts))
            put("icon", webApp.icon)
            put("script_menu_enabled", webApp.scriptMenuEnabled)
        }
        requireNotNull(contentResolver.openOutputStream(destination)) { "无法打开导出文件" }
            .bufferedWriter().use { it.write(json.toString(2)) }
    }

    fun import(source: Uri): WebAppEntity {
        val text = requireNotNull(contentResolver.openInputStream(source)) { "无法打开导入文件" }
            .bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        require(json.optString("format") == "webapp-manager-config" && json.optInt("version") == 1) {
            "不是受支持的 WebApp Manager 配置文件"
        }
        return WebAppEntity(
            id = UUID.randomUUID().toString(),
            name = json.getString("name"),
            url = json.getString("url"),
            userAgent = json.optString("ua"),
            zoom = json.optInt("zoom", 100).coerceIn(50, 200),
            immersive = json.optBoolean("immersive", false),
            statusBarColor = json.optString("status_color", "#3F51B5"),
            navigationBarColor = json.optString("navigation_color", "#000000"),
            scripts = Converters().jsonToScripts(json.optString("scripts", "[]")),
            icon = json.optString("icon"),
            createdTime = System.currentTimeMillis(),
            scriptMenuEnabled = json.optBoolean("script_menu_enabled", true),
        )
    }
}
