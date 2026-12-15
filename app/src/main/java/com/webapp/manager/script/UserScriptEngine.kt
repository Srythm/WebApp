package com.webapp.manager.script

import android.content.Context
import com.webapp.manager.model.ScriptConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.ensureActive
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
        appId: String,
        appUrl: String,
        scripts: List<ScriptConfig>,
        scriptMenuEnabled: Boolean,
    ): PreparedScripts = withContext(Dispatchers.IO) {
        val start = mutableListOf<ScriptConfig>()
        val end = mutableListOf<ScriptConfig>()
        val warnings = mutableListOf<String>()
        scripts.filter { it.enabled }.sortedBy { it.order }.forEach { script ->
            ensureActive()
            val normalizedSource = repairMojibake(script.content)
            if (normalizedSource !== script.content) warnings += "${script.name} 已自动修复文本编码乱码"
            val metadata = parseMetadata(normalizedSource)
            var dependencyBytes = 0L
            val dependencies = try {
                require(metadata.requires.size <= 16) { "依赖数量超过 16 个" }
                metadata.requires.map { url ->
                    ensureActive()
                    val source = loadDependency(url)
                    dependencyBytes += source.toByteArray().size
                    require(dependencyBytes <= 10 * 1024 * 1024) { "依赖总大小超过 10 MB" }
                    source
                }
            } catch (error: Exception) {
                ensureActive()
                warnings += "${script.name} 已跳过，依赖加载失败：${error.message}"
                return@forEach
            }
            val prepared = script.copy(content = buildString {
                appendLine(routeRegistration(script.id))
                appendLine(buildScopeGuard(metadata, appUrl))
                appendLine("run.ran = true; (function() {")
                appendLine(buildCompatibilityPrelude(appId, script, scriptMenuEnabled))
                dependencies.forEach { appendLine(it); appendLine(";") }
                appendLine(normalizedSource)
                appendLine("}).call(window); });")
            })
            if (metadata.runAt == "document-start") start += prepared else end += prepared
        }
        PreparedScripts(start, end, warnings)
    }

    private fun loadDependency(url: String): String {
        dependencyDirectory.mkdirs()
        val cacheFile = File(dependencyDirectory, "${sha256(url)}.js")
        if (cacheFile.isFile && cacheFile.length() in 1L..(10L * 1024 * 1024)) {
            return cacheFile.readText(Charsets.UTF_8)
        }
        val source = ScriptDownloader.download(url).content
        val temp = File.createTempFile("dependency-", ".tmp", dependencyDirectory)
        try {
            temp.writeText(source, Charsets.UTF_8)
            Files.move(temp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return source
        } finally {
            temp.delete()
        }
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal fun repairMojibake(source: String): String {
    val markers = listOf("銆", "锛", "鈥", "鎶", "绔", "浼樺寲", "璁剧疆", "瑙嗛")
    val originalScore = markers.sumOf { marker -> source.countOccurrences(marker) }
    if (originalScore == 0) return source
    val candidate = runCatching {
        String(source.toByteArray(Charset.forName("GB18030")), Charsets.UTF_8)
    }.getOrNull() ?: return source
    val candidateScore = markers.sumOf { marker -> candidate.countOccurrences(marker) }
    return if (candidateScore < originalScore && '\uFFFD' !in candidate) candidate else source
}

private fun String.countOccurrences(marker: String): Int {
    var count = 0
    var offset = indexOf(marker)
    while (offset >= 0) {
        count++
        offset = indexOf(marker, offset + 1)
    }
    return count
}

internal fun buildCompatibilityPrelude(appId: String, script: ScriptConfig, scriptMenuEnabled: Boolean): String {
    val namespace = org.json.JSONObject.quote("wam_${appId}_${script.id}_")
    val name = org.json.JSONObject.quote(script.name)
    return """
        const { unsafeWindow, GM_info, GM_getValue, GM_setValue, GM_setValues, GM_deleteValue,
          GM_listValues, GM_addValueChangeListener, GM_removeValueChangeListener, GM_addStyle,
          GM_download, GM_xmlhttpRequest, GM_registerMenuCommand, GM_unregisterMenuCommand } = (() => {
          const api = {};
          const root = globalThis;
          const prefix = $namespace;
          const read = (key, fallback) => {
            try { const value = localStorage.getItem(prefix + key); return value === null ? fallback : JSON.parse(value); }
            catch (_) { return fallback; }
          };
          const listeners = new Map();
          let sequence = 0;
          const notify = (key, oldValue, newValue, remote) => {
            for (const listener of Array.from(listeners.values())) {
              if (listener.key !== key) continue;
              try { listener.fn(key, oldValue, newValue, remote); }
              catch (error) { console.error(error); }
            }
          };
          const write = (key, value) => {
            const oldValue = read(key);
            const json = JSON.stringify(value);
            if (localStorage.getItem(prefix + key) === json) return;
            localStorage.setItem(prefix + key, json);
            notify(key, oldValue, value, false);
          };
          addEventListener('storage', event => {
            if (event.storageArea !== localStorage || !event.key?.startsWith(prefix)) return;
            const parse = raw => {
              try { return raw === null ? undefined : JSON.parse(raw); }
              catch (_) { return undefined; }
            };
            notify(event.key.slice(prefix.length), parse(event.oldValue), parse(event.newValue), true);
          });
          api.unsafeWindow = window;
          api.GM_info = { script: { name: $name, version: '1.0' } };
          api.GM_getValue = read;
          api.GM_setValue = write;
          api.GM_setValues = (values) => Object.entries(values).forEach(([key, value]) => write(key, value));
          api.GM_deleteValue = (key) => {
            const oldValue = read(key);
            localStorage.removeItem(prefix + key);
            if (oldValue !== undefined) notify(key, oldValue, undefined, false);
          };
          api.GM_listValues = () => Object.keys(localStorage).filter(key => key.startsWith(prefix)).map(key => key.slice(prefix.length));
          api.GM_addValueChangeListener = (key, fn) => {
            listeners.set(++sequence, {key, fn});
            return sequence;
          };
          api.GM_removeValueChangeListener = id => listeners.delete(id);
          api.GM_addStyle = (css) => { const style = document.createElement('style'); style.textContent = css; (document.head || document.documentElement).appendChild(style); return style; };
          api.GM_download = (details) => { const a = document.createElement('a'); a.href = typeof details === 'string' ? details : details.url; a.download = details.name || ''; a.click(); };
          api.GM_xmlhttpRequest = (details) => {
            const controller = new AbortController();
            fetch(details.url, { method: details.method || 'GET', headers: details.headers, body: details.data, credentials: 'include', signal: controller.signal })
              .then(async response => {
                const responseText = await response.text();
                details.onload?.({ status: response.status, statusText: response.statusText, responseText, response: responseText, finalUrl: response.url });
              }).catch(error => details.onerror?.({ error: String(error) }));
            return { abort: () => controller.abort() };
          };
          const commands = root.__webAppManagerCommands || (root.__webAppManagerCommands = []);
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
          api.GM_registerMenuCommand = (label, callback) => {
            commands.push({ label, callback });
            setTimeout(renderMenu, 0);
            return commands.length - 1;
          };
          api.GM_unregisterMenuCommand = (id) => { if (commands[id]) commands[id] = null; };
          addEventListener('DOMContentLoaded', renderMenu, { once: true });
          return api;
        })();
    """.trimIndent()
}
