package io.github.nijasc.ktor.svelte.internal.dev

import java.text.Normalizer

private val TRANSLATABLE_ATTRIBUTES =
    setOf(
        "alt",
        "aria-description",
        "aria-label",
        "aria-placeholder",
        "aria-roledescription",
        "caption",
        "confirm",
        "description",
        "empty",
        "heading",
        "label",
        "message",
        "placeholder",
        "subtitle",
        "summary",
        "title",
        "tooltip",
    )
private val RAW_ELEMENTS = setOf("script", "style", "code", "pre", "textarea")
private val LETTER = Regex("\\p{L}")
private val WHITESPACE = Regex("\\s+")
private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
private val MEMBER_CHAIN = Regex("[A-Za-z_$][\\w$]*(\\??\\.[A-Za-z_$][\\w$]*)+")
private val NUMERIC_ENTITY = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
private val NAMED_ENTITIES =
    mapOf(
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&quot;" to "\"",
        "&apos;" to "'",
        "&#39;" to "'",
        "&nbsp;" to " ",
        "&copy;" to "©",
        "&hellip;" to "…",
        "&mdash;" to "—",
        "&ndash;" to "–",
        "&rsquo;" to "’",
        "&lsquo;" to "‘",
        "&rdquo;" to "”",
        "&ldquo;" to "“",
    )
private val INSTANCE_SCRIPT = Regex("<script(\\s[^>]*)?>", RegexOption.IGNORE_CASE)
private val I18N_IMPORT = Regex("import\\s*\\{([^}]*)\\}\\s*from\\s*(['\"])#i18n\\2\\s*;?")
private val QUOTE_STYLE = Regex("from\\s*(['\"])")
private val OTHER_SCRIPT = Regex("\\bmodule\\b|\\btype\\s*=")
private val LEADING_INDENT = Regex("\\n([ \\t]+)\\S")

internal class TextParameter(
    val name: String,
    val expression: String,
)

internal class TextCandidate(
    val start: Int,
    val end: Int,
    val line: Int,
    val original: String,
    val message: String,
    val parameters: List<TextParameter>,
    val attribute: String?,
    val inScript: Boolean = false,
) {
    fun call(function: String): String {
        if (parameters.isEmpty()) return "m.$function()"
        val arguments = parameters.joinToString(", ") { if (it.name == it.expression) it.name else "${it.name}: ${it.expression}" }
        return "m.$function({ $arguments })"
    }

    fun replacement(function: String): String =
        when {
            inScript -> call(function)
            attribute == null -> "{${call(function)}}"
            else -> "$attribute={${call(function)}}"
        }
}

private class Piece(
    val start: Int,
    var end: Int,
    val expression: Boolean,
)

private fun matchingBrace(
    source: String,
    open: Int,
): Int {
    var depth = 0
    var at = open
    while (at < source.length) {
        when (val char = source[at]) {
            '{' -> depth++
            '}' -> if (--depth == 0) return at
            '"', '\'', '`' -> {
                at++
                while (at < source.length && source[at] != char) {
                    if (source[at] == '\\') at++
                    at++
                }
            }
        }
        at++
    }
    return -1
}

private fun decodeEntities(text: String): String {
    var decoded = text
    NAMED_ENTITIES.forEach { (entity, value) -> decoded = decoded.replace(entity, value) }
    return NUMERIC_ENTITY.replace(decoded) { match ->
        val code = match.groupValues[1]
        val number = if (code.startsWith("x")) code.drop(1).toIntOrNull(16) else code.toIntOrNull()
        number?.let { String(Character.toChars(it)) } ?: match.value
    }
}

private fun parameterBase(expression: String): String {
    val trimmed = expression.trim()
    val base =
        when {
            IDENTIFIER.matches(trimmed) -> trimmed
            MEMBER_CHAIN.matches(trimmed) -> trimmed.substringAfterLast('.')
            else -> "value"
        }
    return when {
        base == "length" || base == "size" -> "count"
        IDENTIFIER.matches(base) -> base
        else -> "value"
    }
}

internal class MessageBuilder {
    val text = StringBuilder()
    val parameters = mutableListOf<TextParameter>()

    fun literal(value: String) {
        text.append(decodeEntities(value).replace(WHITESPACE, " "))
    }

    fun raw(value: String) {
        text.append(value)
    }

    fun expression(value: String) {
        val expression = value.trim()
        val known = parameters.firstOrNull { it.expression == expression }
        val name =
            known?.name ?: run {
                val base = parameterBase(expression)
                var candidate = base
                var number = 2
                while (parameters.any { it.name == candidate }) candidate = "$base${number++}"
                parameters += TextParameter(candidate, expression)
                candidate
            }
        text.append('{').append(name).append('}')
    }
}

private class SvelteScanner(
    private val source: String,
) {
    val found = mutableListOf<TextCandidate>()
    private val pieces = mutableListOf<Piece>()

    private fun lineAt(offset: Int): Int = 1 + (0 until offset).count { source[it] == '\n' }

    private fun hasLetters(pieces: List<Piece>): Boolean =
        pieces.any {
            !it.expression &&
                LETTER.containsMatchIn(source.substring(it.start, it.end))
        }

    private fun build(pieces: List<Piece>): MessageBuilder {
        val builder = MessageBuilder()
        pieces.forEach { piece ->
            val text = source.substring(piece.start, piece.end)
            if (piece.expression) builder.expression(text.substring(1, text.length - 1)) else builder.literal(text)
        }
        return builder
    }

    private fun flush() {
        if (pieces.isEmpty()) return
        val run = pieces.toList()
        pieces.clear()
        if (!hasLetters(run)) return
        var start = run.first().start
        while (start < run.first().end && !run.first().expression && source[start].isWhitespace()) start++
        var end = run.last().end
        while (end > run.last().start && !run.last().expression && source[end - 1].isWhitespace()) end--
        val trimmed =
            run.mapNotNull { piece ->
                Piece(maxOf(piece.start, start), minOf(piece.end, end), piece.expression).takeIf {
                    it.start <
                        it.end
                }
            }
        val builder = build(trimmed)
        val message = builder.text.toString().trim()
        if (message.isEmpty()) return
        found += TextCandidate(start, end, lineAt(start), source.substring(start, end), message, builder.parameters, null)
    }

    private fun addText(at: Int) {
        val last = pieces.lastOrNull()
        if (last != null && !last.expression && last.end == at) last.end = at + 1 else pieces += Piece(at, at + 1, false)
    }

    fun scan(): List<TextCandidate> {
        var at = 0
        while (at < source.length) {
            val char = source[at]
            at =
                when {
                    source.startsWith("<!--", at) -> {
                        flush()
                        source.indexOf("-->", at).let { if (it < 0) source.length else it + 3 }
                    }
                    char == '<' && at + 1 < source.length && (source[at + 1].isLetter() || source[at + 1] == '/') -> {
                        flush()
                        readTag(at)
                    }
                    char == '{' -> {
                        val close = matchingBrace(source, at)
                        if (close < 0) {
                            source.length
                        } else {
                            val inner = source.substring(at + 1, close).trimStart()
                            if (inner.isEmpty() || inner[0] in "#:/@") flush() else pieces += Piece(at, close + 1, true)
                            close + 1
                        }
                    }
                    else -> {
                        addText(at)
                        at + 1
                    }
                }
        }
        flush()
        return found
    }

    private fun skipSpace(from: Int): Int {
        var at = from
        while (at < source.length && source[at].isWhitespace()) at++
        return at
    }

    private fun readTag(open: Int): Int {
        if (source[open + 1] == '/') return source.indexOf('>', open).let { if (it < 0) source.length else it + 1 }
        var at = open + 1
        while (at < source.length && (source[at].isLetterOrDigit() || source[at] in "-:.")) at++
        val name = source.substring(open + 1, at).lowercase()
        var selfClosing = false
        while (at < source.length) {
            at = skipSpace(at)
            if (at >= source.length) break
            if (source[at] == '>') {
                at++
                break
            }
            if (source.startsWith("/>", at)) {
                selfClosing = true
                at += 2
                break
            }
            if (source[at] == '{') {
                val close = matchingBrace(source, at)
                at = if (close < 0) source.length else close + 1
                continue
            }
            val nameStart = at
            while (at < source.length && !source[at].isWhitespace() && source[at] !in "=>/") at++
            if (at == nameStart) {
                at++
                continue
            }
            val attribute = source.substring(nameStart, at)
            val afterName = skipSpace(at)
            if (afterName >= source.length || source[afterName] != '=') continue
            at = skipSpace(afterName + 1)
            if (at >= source.length) break
            at =
                when (val quote = source[at]) {
                    '"', '\'' -> readQuotedValue(nameStart, attribute, at, quote)
                    '{' -> matchingBrace(source, at).let { if (it < 0) source.length else it + 1 }
                    else -> {
                        while (at < source.length && !source[at].isWhitespace() && source[at] != '>') at++
                        at
                    }
                }
        }
        if (!selfClosing && name in RAW_ELEMENTS) {
            val closing = source.indexOf("</$name", at, ignoreCase = true)
            if (closing < 0) return source.length
            if (name == "script" && !OTHER_SCRIPT.containsMatchIn(source.substring(open, at))) {
                found += scanScriptTexts(source, at, closing, ::lineAt)
            }
            return source.indexOf('>', closing).let { if (it < 0) source.length else it + 1 }
        }
        return at
    }

    private fun readQuotedValue(
        nameStart: Int,
        attribute: String,
        open: Int,
        quote: Char,
    ): Int {
        val valuePieces = mutableListOf<Piece>()
        var at = open + 1
        while (at < source.length && source[at] != quote) {
            if (source[at] == '{') {
                val close = matchingBrace(source, at)
                if (close < 0) return source.length
                valuePieces += Piece(at, close + 1, true)
                at = close + 1
            } else {
                val last = valuePieces.lastOrNull()
                if (last != null && !last.expression && last.end == at) last.end = at + 1 else valuePieces += Piece(at, at + 1, false)
                at++
            }
        }
        val end = minOf(at + 1, source.length)
        if (attribute.lowercase() in TRANSLATABLE_ATTRIBUTES && hasLetters(valuePieces)) {
            val builder = build(valuePieces)
            val message = builder.text.toString().trim()
            if (message.isNotEmpty()) {
                found +=
                    TextCandidate(
                        nameStart,
                        end,
                        lineAt(nameStart),
                        source.substring(nameStart, end),
                        message,
                        builder.parameters,
                        attribute,
                    )
            }
        }
        return end
    }
}

internal fun scanSvelteTexts(source: String): List<TextCandidate> = SvelteScanner(source).scan()

internal fun kebabName(name: String): String =
    name
        .replace(Regex("([a-z0-9])([A-Z])"), "$1-$2")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')

internal fun keyContext(pathInSrc: String): String {
    val segments = pathInSrc.split('/')
    val fileName = segments.last().substringBeforeLast('.')
    if (segments.first() != "routes" || !fileName.startsWith("+")) return kebabName(fileName).ifEmpty { "app" }
    val folders =
        segments
            .drop(1)
            .dropLast(1)
            .filterNot { (it.startsWith("(") && it.endsWith(")")) || it.startsWith("[") }
            .map(::kebabName)
            .filter { it.isNotEmpty() }
    val place = folders.lastOrNull()
    return when (fileName) {
        "+layout" -> place?.let { "$it-layout" } ?: "layout"
        "+error" -> place?.let { "$it-error" } ?: "error"
        else -> place ?: "home"
    }
}

internal fun textSlug(message: String): String {
    val plain =
        Normalizer
            .normalize(message.replace(Regex("\\{[^}]*\\}"), " "), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
    return plain
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotEmpty() }
        .take(4)
        .joinToString("-")
        .ifEmpty { "text" }
}

internal fun suggestKey(
    context: String,
    message: String,
    taken: (String) -> Boolean,
): String {
    val raw = "$context-${textSlug(message)}"
    val base = if (raw.first().isLetter()) raw else "t-$raw"
    if (!taken(base)) return base
    var number = 2
    while (taken("$base-$number")) number++
    return "$base-$number"
}

internal fun withMessagesImport(source: String): String {
    val instance = INSTANCE_SCRIPT.findAll(source).firstOrNull { match -> !match.groupValues[1].contains("module") }
    val quote = QUOTE_STYLE.find(source)?.groupValues?.get(1) ?: "'"
    if (instance == null) return "<script lang=\"ts\">\n    import { m } from $quote#i18n$quote;\n</script>\n\n$source"
    val scriptEnd = source.indexOf("</script>", instance.range.last, ignoreCase = true).let { if (it < 0) source.length else it }
    val script = source.substring(instance.range.last + 1, scriptEnd)
    val existing = I18N_IMPORT.find(script)
    if (existing != null) {
        val names =
            existing.groupValues[1]
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        if (names.any { it == "m" || it.endsWith(" as m") }) return source
        val updated = "import { ${(
            listOf(
                "m",
            ) + names
        ).joinToString(", ")} } from ${existing.groupValues[2]}#i18n${existing.groupValues[2]};"
        val start = instance.range.last + 1 + existing.range.first
        return source.substring(0, start) + updated + source.substring(start + existing.value.length)
    }
    val indent = LEADING_INDENT.find(script)?.groupValues?.get(1) ?: "    "
    val insertAt = instance.range.last + 1
    val line = "\n${indent}import { m } from $quote#i18n$quote;"
    if (script.isBlank()) return source.substring(0, insertAt) + line + "\n" + source.substring(scriptEnd)
    return source.substring(0, insertAt) + line + source.substring(insertAt)
}
