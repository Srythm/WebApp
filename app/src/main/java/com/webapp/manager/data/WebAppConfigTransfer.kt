package com.webapp.manager.data

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONObject
import com.webapp.manager.model.ScreenMode
import java.util.UUID
import java.io.InputStream
import java.io.ByteArrayOutputStream

class WebAppConfigTransfer(private val contentResolver: ContentResolver) {
    fun export(webApp: WebAppEntity, destination: Uri) {
        val data = encode(webApp)
        requireNotNull(contentResolver.openOutputStream(destination, "wt")) { "无法打开导出文件" }
            .use { it.write(data) }
    }

    fun import(source: Uri): WebAppEntity =
        requireNotNull(contentResolver.openInputStream(source)) { "无法打开导入文件" }.use(::decode)
}

private const val CONFIG_LIMIT = 8 * 1024 * 1024

internal fun encode(webApp: WebAppEntity): ByteArray {
    val json = JSONObject().apply {
        put("format", "webapp-manager-config")
        put("version", 1)
        put("name", webApp.name)
        put("url", webApp.url)
        put("ua", webApp.userAgent)
        put("zoom", webApp.zoom)
        put("immersive", webApp.immersive)
        put("screen_mode", webApp.screenMode.name)
        put("status_color", webApp.statusBarColor)
        put("navigation_color", webApp.navigationBarColor)
        put("scripts", Converters().scriptsToJson(webApp.scripts))
        put("isolated_profile", webApp.isolatedProfile)
        put("script_menu_enabled", webApp.scriptMenuEnabled)
    }
    return json.toString(2).toByteArray().also { require(it.size <= CONFIG_LIMIT) { "配置文件超过 8 MB" } }
}

internal fun decode(input: InputStream): WebAppEntity {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(bytes.size() + count <= CONFIG_LIMIT) { "配置文件超过 8 MB" }
        bytes.write(buffer, 0, count)
    }
    val json = JSONObject(bytes.toString("UTF-8"))
    require(json.optString("format") == "webapp-manager-config" && json.optInt("version") == 1) {
        "不是受支持的 WebApp Manager 配置文件"
    }
    return WebAppEntity(
        id = UUID.randomUUID().toString(),
        name = json.getString("name"),
        url = json.getString("url"),
        userAgent = json.optString("ua"),
        zoom = json.optInt("zoom", 100),
        immersive = json.optBoolean("immersive", false),
        screenMode = ScreenMode.entries.find { it.name == json.optString("screen_mode") } ?: ScreenMode.FULLSCREEN,
        statusBarColor = json.optString("status_color", "#3F51B5"),
        navigationBarColor = json.optString("navigation_color", "#000000"),
        scripts = Converters().parseScripts(json.optString("scripts", "[]"))
            .mapIndexed { index, script -> script.copy(enabled = false, order = index) },
        icon = "",
        createdTime = System.currentTimeMillis(),
        isolatedProfile = json.optBoolean("isolated_profile", false),
        scriptMenuEnabled = json.optBoolean("script_menu_enabled", true),
    ).validated()
}
