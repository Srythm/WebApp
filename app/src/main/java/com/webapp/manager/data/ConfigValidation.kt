package com.webapp.manager.data

import java.net.URI
import java.net.IDN

private val color = Regex("^#[0-9A-Fa-f]{6}$")

internal fun WebAppEntity.validated(): WebAppEntity {
    require(name.isNotBlank()) { "名称不能为空" }
    val address = url.trim()
    val normalized = if ("://" in address) address else "https://$address"
    val uri = runCatching {
        val parsed = URI(normalized)
        if (parsed.host != null) parsed else {
            val host = parsed.rawAuthority.substringBefore(':')
            URI(normalized.replaceFirst("//$host", "//" + IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)))
        }
    }.getOrNull()
    require(uri != null && uri.scheme?.lowercase() in setOf("https", "http") &&
        uri.rawUserInfo == null && !uri.host.isNullOrBlank() && uri.port <= 65535) { "请输入有效的 HTTP(S) 网址" }
    val metadataBytes = listOf(name, url, userAgent, icon).sumOf { it.toByteArray().size }
    require(metadataBytes <= 64 * 1024) { "名称、网址、UA 和图标路径合计不能超过 64 KB" }
    require(color.matches(statusBarColor) && color.matches(navigationBarColor)) { "颜色格式应为 #RRGGBB" }
    require(zoom in 50..200) { "缩放比例应为 50% 到 200%" }
    val cleanScripts = scripts.map { it.copy(sourceUrl = it.sourceUrl.trim()) }
    require(cleanScripts.map { it.id }.distinct().size == cleanScripts.size &&
        cleanScripts.all { it.id.isNotBlank() && it.name.isNotBlank() }) { "脚本标识重复或名称为空" }
    require(cleanScripts.all { it.sourceUrl.isEmpty() || isHttpUrl(it.sourceUrl) }) { "脚本来源链接必须使用 HTTP 或 HTTPS" }
    require(Converters().scriptsToJson(cleanScripts).toByteArray().size <= 1536 * 1024) {
        "脚本数据总量超过 1.5 MB，请精简后再保存"
    }
    return copy(
        name = name.trim(),
        url = normalized.replaceFirst(uri.scheme, uri.scheme.lowercase()),
        scripts = cleanScripts,
    )
}

private fun isHttpUrl(value: String): Boolean = runCatching {
    URI(value).scheme?.lowercase() in setOf("http", "https")
}.getOrDefault(false)
