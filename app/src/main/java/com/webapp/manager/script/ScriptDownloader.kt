package com.webapp.manager.script

import java.net.HttpURLConnection
import java.net.URI

data class DownloadedScript(val name: String, val content: String)

internal fun scriptUri(url: String): URI {
    val uri = runCatching { URI(url.trim()) }.getOrNull()
    require(uri != null && uri.scheme?.lowercase() in setOf("https", "http") &&
        !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.port <= 65535) {
        "请输入有效的 HTTP 或 HTTPS 脚本链接"
    }
    return uri
}

object ScriptDownloader {
    private const val MAX_SCRIPT_BYTES = 10 * 1024 * 1024

    fun download(url: String): DownloadedScript {
        val uri = scriptUri(url)
        val connection = uri.toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "WebApp Manager Script Downloader/1.0")
        connection.setRequestProperty("Cache-Control", "no-cache")
        try {
            require(connection.responseCode in 200..299) { "下载失败：HTTP ${connection.responseCode}" }
            require(connection.contentType?.substringBefore(';')?.trim()?.lowercase() !in
                setOf("text/html", "application/xhtml+xml")) { "下载到的是网页，请使用脚本直链" }
            val declaredLength = connection.contentLengthLong
            require(declaredLength <= MAX_SCRIPT_BYTES || declaredLength < 0) { "脚本文件不能超过 10 MB" }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= MAX_SCRIPT_BYTES) { "脚本文件不能超过 10 MB" }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
            val content = bytes.toString(Charsets.UTF_8)
            require(content.isNotBlank()) { "下载到的脚本为空" }
            require(!content.trimStart().removePrefix("\uFEFF").trimStart().startsWith("<")) {
                "下载到的是标记文档，请使用脚本直链"
            }
            val fallbackName = uri.path.substringAfterLast('/').substringBeforeLast('.').ifBlank { "下载的脚本" }
            return DownloadedScript(extractScriptName(content) ?: fallbackName, content)
        } finally {
            connection.disconnect()
        }
    }
}

internal fun extractScriptName(content: String): String? = content.lineSequence()
    .map { it.trim() }
    .firstOrNull { it.startsWith("// @name ") || it.startsWith("// @name\t") }
    ?.removePrefix("// @name")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
