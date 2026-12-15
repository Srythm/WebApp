package com.webapp.manager.script

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Assert.assertThrows
import java.net.ServerSocket
import java.net.InetAddress
import kotlin.concurrent.thread

class ScriptDownloaderTest {
    @Test
    fun extractsNameFromUserscriptHeader() {
        assertEquals("网页优化", extractScriptName("// ==UserScript==\n// @name 网页优化\n// ==/UserScript=="))
    }

    @Test fun freshDownloadAndRejectHtml() {
        for (bad in listOf("http:bad", "https://user:pw@example.org/a.js", "file:///a.js")) {
            assertThrows(IllegalArgumentException::class.java) { scriptUri(bad) }
        }
        ServerSocket(0, 3, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(isDaemon = true) {
                for (body in listOf("original", "updated", "<html>login</html>")) {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val headers = socket.getInputStream().bufferedReader()
                        while (!headers.readLine().isNullOrEmpty()) Unit
                        val response = "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: ${body.length}\r\n\r\n$body"
                        socket.getOutputStream().write(response.toByteArray())
                    }
                }
            }
            val url = "http://127.0.0.1:${server.localPort}/a.js"
            assertEquals("original", ScriptDownloader.download(url).content)
            assertEquals("updated", ScriptDownloader.download(url).content)
            assertThrows(IllegalArgumentException::class.java) { ScriptDownloader.download(url) }
            worker.join(3000)
        }
    }
}
