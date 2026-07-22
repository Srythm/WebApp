package com.webapp.manager.script

import android.content.Context
import com.webapp.manager.model.ScriptConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.nio.charset.Charset

data class PreparedScripts(
    val documentStart: List<ScriptConfig>,
    val documentEnd: List<ScriptConfig>,
    val warnings: List<String>,
)

class UserScriptEngine(context: Context) {
    private val dependencyDirectory = File(context.filesDir, "scripts/dependencies")

    suspend fun prepare(
        scripts: List<ScriptConfig>,
        scriptMenuEnabled: Boolean,
    ): PreparedScripts = withContext(Dispatchers.IO) {
        val start = mutableListOf<ScriptConfig>()
        val end = mutableListOf<ScriptConfig>()
        val warnings = mutableListOf<String>()
        scripts.filter { it.enabled }.sortedBy { it.order }.forEach { script ->
            val normalizedSource = repairMojibake(script.content)
            if (normalizedSource !== script.content) warnings += "${script.name} 已自动修复文本编码乱码"
            val metadata = parseMetadata(normalizedSource)
            val dependencies = metadata.requires.mapNotNull { url ->
                runCatching { loadDependency(url) }.onFailure {
                    warnings += "${script.name} 依赖加载失败：$url (${it.message})"
                }.getOrNull()
            }
            val prepared = script.copy(content = buildString {
                appendLine(buildCompatibilityPrelude(script, scriptMenuEnabled))
                dependencies.forEach { appendLine(it) }
                appendLine(normalizedSource)
            })
            if (metadata.runAt == "document-start") start += prepared else end += prepared
        }
        PreparedScripts(start, end, warnings)
    }

    private fun loadDependency(url: String): String {
        dependencyDirectory.mkdirs()
        val cacheFile = File(dependencyDirectory, "${sha256(url)}.js")
        if (cacheFile.isFile && cacheFile.length() > 0) return cacheFile.readText(Charsets.UTF_8)
        val uri = URI(url)
        require(uri.scheme == "https" || uri.scheme == "http") { "仅支持 HTTP(S) 依赖" }
        val connection = uri.toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "WebApp Manager Userscript Loader/1.0")
        try {
            require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            val source = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            cacheFile.writeText(source, Charsets.UTF_8)
            return source
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal fun repairMojibake(source: String): String {
    val markers = listOf("銆", "锛", "鈥", "鎶", "绔", "浼樺寲", "璁剧疆", "瑙嗛")
    val originalScore = markers.sumOf { marker -> source.windowed(marker.length, 1).count { it == marker } }
    if (originalScore == 0) return source
    val candidate = runCatching {
        String(source.toByteArray(Charset.forName("GB18030")), Charsets.UTF_8)
    }.getOrNull() ?: return source
    val candidateScore = markers.sumOf { marker -> candidate.windowed(marker.length, 1).count { it == marker } }
    return if (candidateScore < originalScore) candidate else source
}

internal data class UserScriptMetadata(val requires: List<String>, val runAt: String)

internal fun parseMetadata(source: String): UserScriptMetadata {
    var inHeader = false
    val requires = mutableListOf<String>()
    var runAt = "document-end"
    source.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        when {
            line == "// ==UserScript==" -> inHeader = true
            line == "// ==/UserScript==" -> inHeader = false
            inHeader && line.startsWith("// @require") -> line.removePrefix("// @require")
                .trim().takeIf { it.isNotEmpty() }?.let(requires::add)
            inHeader && line.startsWith("// @run-at") -> runAt = line.removePrefix("// @run-at").trim()
        }
    }
    return UserScriptMetadata(requires, runAt)
}

private fun buildCompatibilityPrelude(script: ScriptConfig, scriptMenuEnabled: Boolean): String {
    val namespace = "wam_${script.id.replace(Regex("[^A-Za-z0-9_]"), "_")}_"
    val name = org.json.JSONObject.quote(script.name)
    return """
        (() => {
          const root = globalThis;
          const prefix = '$namespace';
          const read = (key, fallback) => {
            try { const value = localStorage.getItem(prefix + key); return value === null ? fallback : JSON.parse(value); }
            catch (_) { return fallback; }
          };
          const write = (key, value) => localStorage.setItem(prefix + key, JSON.stringify(value));
          root.unsafeWindow ??= window;
          root.GM_info ??= { script: { name: $name, version: '1.0' } };
          root.GM_getValue ??= read;
          root.GM_setValue ??= write;
          root.GM_setValues ??= (values) => Object.entries(values).forEach(([key, value]) => write(key, value));
          root.GM_deleteValue ??= (key) => localStorage.removeItem(prefix + key);
          root.GM_listValues ??= () => Object.keys(localStorage).filter(key => key.startsWith(prefix)).map(key => key.slice(prefix.length));
          root.GM_addValueChangeListener ??= () => 0;
          root.GM_removeValueChangeListener ??= () => {};
          root.GM_addStyle ??= (css) => { const style = document.createElement('style'); style.textContent = css; (document.head || document.documentElement).appendChild(style); return style; };
          root.GM_download ??= (details) => { const a = document.createElement('a'); a.href = typeof details === 'string' ? details : details.url; a.download = details.name || ''; a.click(); };
          root.GM_xmlhttpRequest ??= (details) => {
            const controller = new AbortController();
            fetch(details.url, { method: details.method || 'GET', headers: details.headers, body: details.data, credentials: 'include', signal: controller.signal })
              .then(async response => {
                const responseText = await response.text();
                details.onload?.({ status: response.status, statusText: response.statusText, responseText, response: responseText, finalUrl: response.url });
              }).catch(error => details.onerror?.({ error: String(error) }));
            return { abort: () => controller.abort() };
          };
          const commands = root.__webAppManagerCommands ??= [];
          const menuEnabled = $scriptMenuEnabled;
          const renderMenu = () => {
            if (!menuEnabled) return;
            if (!document.body || !commands.some(Boolean) || document.getElementById('webapp-manager-script-menu')) return;
            const button = document.createElement('button');
            button.id = 'webapp-manager-script-menu';
            button.textContent = '脚本';
            button.style.cssText = 'position:fixed;right:16px;bottom:16px;z-index:2147483647;padding:9px 14px;border:0;border-radius:18px;background:#3f51b5;color:white;font:14px sans-serif;box-shadow:0 2px 8px #0006;';
            button.addEventListener('click', () => {
              let panel = document.getElementById('webapp-manager-script-panel');
              if (panel) { panel.remove(); return; }
              panel = document.createElement('div');
              panel.id = 'webapp-manager-script-panel';
              panel.style.cssText = 'position:fixed;right:16px;bottom:58px;z-index:2147483647;min-width:180px;padding:8px;border-radius:10px;background:#fff;color:#222;box-shadow:0 4px 18px #0008;font:14px sans-serif;';
              commands.forEach(command => {
                if (!command) return;
                const item = document.createElement('button');
                item.textContent = String(command.label).replace(/\d?\uFFFD\d?/g, '').trim();
                item.style.cssText = 'display:block;width:100%;padding:10px;border:0;background:transparent;color:inherit;text-align:left;';
                item.addEventListener('click', () => { panel.remove(); command.callback(); });
                panel.appendChild(item);
              });
              document.body.appendChild(panel);
            });
            document.body.appendChild(button);
          };
          root.GM_registerMenuCommand ??= (label, callback) => {
            commands.push({ label, callback });
            setTimeout(renderMenu, 0);
            return commands.length - 1;
          };
          root.GM_unregisterMenuCommand ??= (id) => { if (commands[id]) commands[id] = null; };
          addEventListener('DOMContentLoaded', renderMenu, { once: true });
        })();
    """.trimIndent()
}
