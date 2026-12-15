package com.webapp.manager.ui

/** Page boundaries are editor state only. Never insert line breaks into the source. */
internal class ScriptPages(source: String) {
    private val chunks = splitSource(source).toMutableList()
    val count get() = chunks.size
    operator fun get(index: Int) = chunks[index]

    fun store(index: Int, text: String) { chunks[index] = text }

    fun replace(index: Int, text: String, cursor: Int): Pair<Int, Int> {
        val parts = splitSource(text)
        chunks.removeAt(index)
        chunks.addAll(index, parts)
        var offset = cursor
        parts.forEachIndexed { i, part ->
            if (offset <= part.length) return index + i to offset
            offset -= part.length
        }
        error("Invalid cursor")
    }

    fun content(index: Int, text: String): String {
        chunks[index] = text
        return chunks.joinToString("")
    }

    private fun splitSource(source: String): List<String> = buildList {
        var start = 0
        do {
            var end = minOf(start + PAGE_CHARS, source.length)
            if (end < source.length) {
                val line = source.substring(start + HALF_PAGE_CHARS, end).lastIndexOf('\n')
                if (line >= 0) end = start + HALF_PAGE_CHARS + line + 1
                else if (source[end - 1].isHighSurrogate() ||
                    (source[end - 1] == '\r' && source[end] == '\n')) end--
            }
            add(source.substring(start, end))
            start = end
        } while (start < source.length)
    }

    companion object {
        const val PAGE_CHARS = 4096
        const val HALF_PAGE_CHARS = PAGE_CHARS / 2
        const val REPARTITION_AT = PAGE_CHARS * 2
    }
}
