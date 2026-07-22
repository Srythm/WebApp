package com.webapp.manager.webview

import android.util.Log
import android.webkit.WebView
import com.webapp.manager.model.ScriptConfig
import org.json.JSONObject

class ScriptInjector {
    fun inject(webView: WebView, scripts: List<ScriptConfig>) {
        scripts.asSequence()
            .filter { it.enabled }
            .sortedBy { it.order }
            .forEach { script ->
                webView.evaluateJavascript(buildInjectionScript(script)) { result ->
                    Log.d(TAG, "Script '${script.name}' result: $result")
                }
            }
    }

    companion object { private const val TAG = "WebAppScriptInjector" }
}

internal fun buildBrowserZoomScript(zoom: Int): String {
    val factor = zoom.coerceIn(50, 200) / 100.0
    return """
        (() => {
          const factor = $factor;
          let viewportApplied = false;
          let lastApplied = '';
          const applyViewportZoom = (meta) => {
            const current = meta.getAttribute('content') || '';
            if (current === lastApplied) return;
            const parts = current.split(',').map(part => part.trim()).filter(Boolean);
            const index = parts.findIndex(part => /^initial-scale\s*=/i.test(part));
            const originalScale = index >= 0 ? Number(parts[index].split('=')[1]) : 1;
            const scaled = Math.max(0.1, Math.min(10, (Number.isFinite(originalScale) ? originalScale : 1) * factor));
            const value = 'initial-scale=' + scaled;
            if (index >= 0) parts[index] = value; else parts.push(value);
            lastApplied = parts.join(',');
            viewportApplied = true;
            meta.setAttribute('content', lastApplied);
            console.info('[WebApp Manager] browser zoom viewport:', '${zoom}%', current, '=>', lastApplied);
          };
          const findViewport = () => {
            const meta = document.querySelector('meta[name="viewport" i]');
            if (meta) applyViewportZoom(meta);
          };
          new MutationObserver(findViewport).observe(document.documentElement, {
            subtree: true,
            childList: true,
            attributes: true,
            attributeFilter: ['content']
          });
          findViewport();
          addEventListener('DOMContentLoaded', () => {
            findViewport();
            if (!viewportApplied && factor !== 1) {
              const style = document.createElement('style');
              style.id = 'webapp-manager-browser-zoom-fallback';
              style.textContent = 'html { zoom: ' + factor + ' !important; }';
              (document.head || document.documentElement).appendChild(style);
              console.info('[WebApp Manager] browser zoom CSS fallback:', '${zoom}%');
            }
          }, { once: true });
          if (factor === 1) {
            console.info('[WebApp Manager] browser zoom:', '100%');
          }
        })();
    """.trimIndent()
}

internal fun buildInjectionScript(script: ScriptConfig): String {
    val quotedName = JSONObject.quote(script.name)
    return """
        (function() {
          try {
            (function() {
        ${script.content.prependIndent("      ")}
            }).call(window);
            console.info('[WebApp Manager] script executed:', $quotedName);
            return 'ok';
          } catch (error) {
            console.error('[WebApp Manager] script failed:', $quotedName, error);
            return 'error: ' + String(error);
          }
        })();
    """.trimIndent()
}
