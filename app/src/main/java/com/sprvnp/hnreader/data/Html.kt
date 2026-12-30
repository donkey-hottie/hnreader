package com.sprvnp.hnreader.data

sealed interface Block {
    data class Text(val text: String, val marks: List<Mark> = emptyList(), val quote: Boolean = false) : Block
    data class Code(val text: String) : Block
}

data class Mark(val from: Int, val to: Int, val url: String?)

object Html {
    fun parse(html: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val text = StringBuilder()
        val marks = mutableListOf<Mark>()
        val open = ArrayDeque<Triple<String, Int, String?>>()
        var pre = false

        fun close(tag: String) {
            val at = open.indexOfLast { it.first == tag }
            if (at < 0) return
            val (_, from, url) = open.removeAt(at)
            if (text.length > from) marks += Mark(from, text.length, url)
        }

        fun flush() {
            while (open.isNotEmpty()) close(open.last().first)
            if (pre) {
                val code = text.toString().trimEnd().trimStart('\n').trimIndent()
                if (code.isNotBlank()) blocks += Block.Code(code)
            } else {
                paragraph(text.toString(), marks.toList())?.let(blocks::add)
            }
            text.clear()
            marks.clear()
        }

        var i = 0
        while (i < html.length) {
            val c = html[i]
            when {
                c == '<' && html.indexOf('>', i) > 0 -> {
                    val end = html.indexOf('>', i)
                    val tag = html.substring(i + 1, end).trim()
                    val name = tag.trimStart('/').takeWhile { it.isLetterOrDigit() }.lowercase()
                    val closing = tag.startsWith("/")
                    when (name) {
                        "p" -> if (!pre) flush()
                        "br" -> text.append('\n')
                        "pre" -> { flush(); pre = !closing }
                        "i", "em" -> if (closing) close("i") else open += Triple("i", text.length, null)
                        "a" -> if (closing) close("a") else open += Triple("a", text.length, link(tag))
                    }
                    i = end + 1
                }
                c == '&' -> {
                    val end = html.indexOf(';', i)
                    val letter = if (end in i + 2..i + 10) entity(html.substring(i + 1, end)) else null
                    if (letter != null) { text.append(letter); i = end + 1 } else { text.append('&'); i++ }
                }
                c == '\n' && !pre -> { text.append(' '); i++ }
                else -> { text.append(c); i++ }
            }
        }
        flush()
        return blocks
    }

    private fun paragraph(raw: String, marks: List<Mark>): Block.Text? {
        var start = raw.indexOfFirst { !it.isWhitespace() }
        if (start < 0) return null
        val quote = raw[start] == '>'
        if (quote) while (start < raw.length && (raw[start] == '>' || raw[start].isWhitespace())) start++
        val end = raw.indexOfLast { !it.isWhitespace() } + 1
        if (start >= end) return null
        return Block.Text(
            raw.substring(start, end),
            marks.mapNotNull {
                val from = (it.from - start).coerceIn(0, end - start)
                val to = (it.to - start).coerceIn(0, end - start)
                if (to > from) Mark(from, to, it.url) else null
            },
            quote,
        )
    }

    private fun link(tag: String): String? {
        val raw = Regex("""href\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1) ?: return null
        val url = decode(raw)
        return when {
            url.startsWith("https://") || url.startsWith("http://") -> url
            url.startsWith("item?id=") -> "https://news.ycombinator.com/$url"
            else -> null
        }
    }

    fun decode(s: String): String = Regex("&(#?[0-9a-zA-Z]{1,8});").replace(s) { entity(it.groupValues[1]) ?: it.value }

    private fun entity(name: String): String? = when {
        name.startsWith("#x", ignoreCase = true) -> point(name.drop(2).toIntOrNull(16))
        name.startsWith("#") -> point(name.drop(1).toIntOrNull())
        else -> when (name) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> "\u00a0"
            else -> null
        }
    }

    private fun point(code: Int?): String? =
        if (code != null && code > 0 && Character.isValidCodePoint(code)) String(Character.toChars(code)) else null
}
