package com.webapp.manager.ui

import org.junit.Assert.*
import org.junit.Test

class ScriptPagesTest {
    @Test fun roundTripLongLinesUnicodeAndCrLf() {
        val source = ("x".repeat(4095) + "🚀" + "y".repeat(4093) + "\r\n").repeat(130)
        val pages = ScriptPages(source)
        assertTrue(pages.count > 200)
        repeat(pages.count) {
            assertTrue(pages[it].length <= 4096)
            assertFalse(pages[it].endsWith('\r') || pages[it].last().isHighSurrogate())
        }
        assertEquals(source, pages.content(0, pages[0]))
    }

    @Test fun pasteAndEditAcrossPages() {
        val pages = ScriptPages("")
        val paste = "a".repeat(24000)
        val (page, offset) = pages.replace(0, paste, 10000)
        assertEquals(10000, page * 4096 + offset)
        pages.store(0, "b" + pages[0])
        assertEquals("b" + paste + "c", pages.content(pages.count - 1, pages[pages.count - 1] + "c"))
    }
}
