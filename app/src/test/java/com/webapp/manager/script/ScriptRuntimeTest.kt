package com.webapp.manager.script

import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.webview.buildInjectionScript
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException

class ScriptRuntimeTest {
    private fun generate(app: String, id: String, rules: String = ""): String {
        val script = ScriptConfig(id, id, "")
        val metadata = parseMetadata("// ==UserScript==\n$rules\n// ==/UserScript==")
        val body = buildScopeGuard(metadata, "https://example.org/") + "\n" +
            buildCompatibilityPrelude(app, script, false) + """

            seen.push([GM_info.script.name, GM_getValue('key', '-')]);
            GM_setValue('key', GM_info.script.name);
            """
        return buildInjectionScript(script.copy(content = body))
    }

    @Test
    fun generatedJavascriptRespectsOriginsFramesExclusionsAndStorage() {
        val node = try {
            ProcessBuilder("node", "-").redirectErrorStream(true).start()
        } catch (missing: IOException) {
            assumeTrue("Install Node.js to run the JavaScript integration test", false)
            return
        }
        val rules = "// @match https://*.test.org/*\n// @noframes\n// @exclude */private/*"
        node.outputStream.bufferedWriter().use { input ->
            input.write("""
                const assert = require('node:assert/strict');
                const window = globalThis, seen = [], store = new Map();
                window.top = window;
                const addEventListener = () => {};
                const localStorage = {getItem:k=>store.get(k) ?? null, setItem:(k,v)=>store.set(k,v)};
                let location = new URL('https://example.org/home');
                ${generate("app", "first")}
                ${generate("app", "second")}
                ${generate("app", "first")}
                ${generate("other", "first")}
                assert.deepEqual(seen, [['first','-'],['second','-'],['first','first'],['first','-']]);
                location = new URL('https://a.test.org/home');
                ${generate("app", "blocked")}
                ${generate("app", "matched", rules)}
                window.top = {};
                ${generate("app", "frame", rules)}
                window.top = window;
                location = new URL('https://test.org/private/page');
                ${generate("app", "excluded", rules)}
                location = new URL('https://faketest.org/');
                ${generate("app", "unrelated", rules)}
                assert.deepEqual(seen.slice(4), [['matched','-']]);
            """.trimIndent())
        }
        val output = node.inputStream.bufferedReader().readText()
        assertEquals(output, 0, node.waitFor())
    }
}
