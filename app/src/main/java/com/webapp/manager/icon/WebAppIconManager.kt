package com.webapp.manager.icon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import com.webapp.manager.data.WebAppEntity
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

class WebAppIconManager(context: Context) {
    private val iconDirectory = File(context.filesDir, "icons")

    fun ensureIcon(webApp: WebAppEntity): WebAppEntity {
        val existing = webApp.icon.takeIf { it.isNotBlank() }?.let(::File)
        if (existing?.isFile == true && existing.length() > 0) return webApp
        val bitmap = runCatching { downloadSiteIcon(webApp.url) }.getOrNull() ?: return webApp
        iconDirectory.mkdirs()
        val iconFile = File(iconDirectory, "${safeName(webApp.id)}-${UUID.randomUUID()}.png")
        try {
            iconFile.outputStream().use { output -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) }
        } catch (failure: Exception) {
            iconFile.delete()
            throw failure
        } finally {
            bitmap.recycle()
        }
        return webApp.copy(icon = iconFile.absolutePath)
    }

    fun delete(webApp: WebAppEntity) {
        webApp.icon.takeIf { it.isNotBlank() }?.let(::File)?.takeIf {
            it.parentFile?.absolutePath == iconDirectory.absolutePath &&
                (it.name == "${safeName(webApp.id)}.png" || it.name.startsWith("${safeName(webApp.id)}-"))
        }?.delete()
    }

    private fun downloadSiteIcon(pageUrl: String): Bitmap? {
        val pageUri = URI(pageUrl)
        val candidates = buildList {
            downloadText(pageUri)?.let { html -> findIconHref(html)?.let { add(pageUri.resolve(it)) } }
            add(URI(pageUri.scheme, pageUri.authority, "/favicon.ico", null, null))
        }.distinct()
        return candidates.firstNotNullOfOrNull { uri ->
            runCatching { downloadBitmap(uri) }.getOrNull()
        }
    }

    private fun downloadText(uri: URI): String? {
        val connection = open(uri)
        return try {
            if (connection.responseCode !in 200..299) return null
            val bytes = readLimited(connection, MAX_HTML_BYTES)
            bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadBitmap(uri: URI): Bitmap? {
        val connection = open(uri)
        return try {
            if (connection.responseCode !in 200..299) return null
            val bytes = readLimited(connection, MAX_ICON_BYTES)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > ICON_SIZE * 2) {
                options.inSampleSize *= 2
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            if (decoded.width == ICON_SIZE && decoded.height == ICON_SIZE) decoded else {
                decoded.scale(ICON_SIZE, ICON_SIZE, true).also { decoded.recycle() }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(uri: URI): HttpURLConnection {
        require(uri.scheme == "http" || uri.scheme == "https")
        return (uri.toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 WebApp Manager Favicon Loader")
        }
    }

    private fun readLimited(connection: HttpURLConnection, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= limit) { "响应内容过大" }
                output.write(buffer, 0, read)
            }
        }
        return output.toByteArray()
    }

    private fun findIconHref(html: String): String? = LINK_REGEX.findAll(html).firstNotNullOfOrNull { match ->
        val tag = match.value
        val rel = ATTRIBUTE_REGEX.findAll(tag).firstOrNull { it.groupValues[1].equals("rel", true) }?.groupValues?.get(3)
        if (rel?.contains("icon", ignoreCase = true) != true) return@firstNotNullOfOrNull null
        ATTRIBUTE_REGEX.findAll(tag).firstOrNull { it.groupValues[1].equals("href", true) }?.groupValues?.get(3)
    }

    private fun safeName(value: String): String = value.replace(Regex("[^A-Za-z0-9_-]"), "_")

    companion object {
        private const val ICON_SIZE = 192
        private const val MAX_HTML_BYTES = 512 * 1024
        private const val MAX_ICON_BYTES = 2 * 1024 * 1024
        private val LINK_REGEX = Regex("<link\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val ATTRIBUTE_REGEX = Regex("([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(['\"])(.*?)\\2", RegexOption.DOT_MATCHES_ALL)

        fun loadBitmap(webApp: WebAppEntity): Bitmap? = webApp.icon.takeIf { it.isNotBlank() }
            ?.let(BitmapFactory::decodeFile)
    }
}
