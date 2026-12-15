package com.webapp.manager.script

import org.json.JSONArray
import org.json.JSONObject

internal data class UserScriptMetadata(
    val requires: List<String>,
    val runAt: String,
    val matches: List<String>,
    val includes: List<String>,
    val excludes: List<String>,
    val excludedMatches: List<String>,
    val noFrames: Boolean,
)

internal fun parseMetadata(source: String): UserScriptMetadata {
    val fields = mutableMapOf<String, MutableList<String>>()
    var inHeader = false
    for (line in source.lineSequence().map { it.trim() }) {
        if (line == "// ==UserScript==") inHeader = true
        if (line == "// ==/UserScript==" && inHeader) break
        if (!inHeader || !line.startsWith("//")) continue
        val field = line.drop(2).trimStart()
        if (!field.startsWith('@')) continue
        val key = field.takeWhile { !it.isWhitespace() }
        fields.getOrPut(key) { mutableListOf() }.add(field.drop(key.length).trim())
    }
    return UserScriptMetadata(
        fields["@require"].orEmpty().filter(String::isNotBlank),
        fields["@run-at"]?.lastOrNull() ?: "document-end",
        fields["@match"].orEmpty(), fields["@include"].orEmpty(),
        fields["@exclude"].orEmpty(), fields["@exclude-match"].orEmpty(),
        "@noframes" in fields,
    )
}

// Check the document that actually receives the script, including redirects and frames.
internal fun buildScopeGuard(metadata: UserScriptMetadata, appUrl: String): String = """
    if (!(() => {
      if (!['https:', 'http:'].includes(location.protocol)) return false;
      if (${metadata.noFrames} && window !== window.top) return false;
      const glob = (pattern, text) => {
        const parts = pattern.split('*');
        if (parts.length === 1) return text === pattern;
        const first = parts.shift(), last = parts.pop();
        if (!text.startsWith(first) || !text.endsWith(last)) return false;
        let pos = first.length;
        for (const part of parts) {
          const next = text.indexOf(part, pos);
          if (next < 0) return false;
          pos = next + part.length;
        }
        return pos <= text.length - last.length;
      };
      const match = pattern => {
        if (pattern === '<all_urls>') return true;
        const rule = /^(https?|\*):\/\/([^/]+)(\/.*)$/.exec(pattern);
        if (!rule || (rule[1] !== '*' && rule[1] + ':' !== location.protocol)) return false;
        const host = rule[2].toLowerCase();
        const domain = host.startsWith('*.') ? host.slice(2) : host;
        const allowed = host === '*' || domain === location.hostname ||
          (host.startsWith('*.') && location.hostname.endsWith('.' + domain));
        return allowed && glob(rule[3], location.pathname + location.search);
      };
      const include = pattern => glob(pattern, location.href);
      if (${JSONArray(metadata.excludes)}.some(include) || ${JSONArray(metadata.excludedMatches)}.some(match)) return false;
      const matches = ${JSONArray(metadata.matches)}, includes = ${JSONArray(metadata.includes)};
      if (matches.length || includes.length) return matches.some(match) || includes.some(include);
      return location.origin === new URL(${JSONObject.quote(appUrl)}).origin;
    })()) return;
""".trimIndent()

// Recheck scripts that did not match the initial URL, without stacking handlers on revisits.
internal fun routeRegistration(id: String): String = """
    ((id, run) => {
      const key = Symbol.for('webapp-manager.routes');
      if (!window[key]) {
        const handlers = window[key] = new Map();
        const changed = () => {
          for (const handler of handlers.values()) {
            try { handler(); } catch (error) { console.error(error); }
          }
        };
        for (const method of ['pushState', 'replaceState']) {
          const original = history[method];
          history[method] = function(...args) {
            const result = original.apply(this, args);
            Promise.resolve().then(changed);
            return result;
          };
        }
        addEventListener('popstate', changed);
        addEventListener('hashchange', changed);
      }
      const handlers = window[key];
      if (!handlers.has(id)) { handlers.set(id, run); run(); }
    })(${JSONObject.quote(id)}, function run() {
        if (run.ran) return;
""".trimIndent()
