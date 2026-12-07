package io.github.nijasc.ktor.svelte.internal.dev

private val SCRIPT_LETTER = Regex("\\p{L}")
private val SCRIPT_WHITESPACE = Regex("\\s+")
private val OPERAND = Regex("[A-Za-z_$][\\w$]*(\\??\\.[A-Za-z_$][\\w$]*)*")
private val ADDRESS_LIKE = Regex("^(https?:|mailto:|tel:|data:|/|\\.{1,2}/|#|@|\\$)|://")
private val FILE_NAME = Regex("[\\w.-]+\\.[A-Za-z0-9]{1,5}")
private val CODE_LIKE = Regex("[=<>]|\\(\\)|[a-z]/[a-z]|[A-Za-z]:[A-Za-z]|\\b\\w+\\.(kts?|ts|js|svelte|json|css|html|md)\\b")
private val CLASS_WORD = Regex("[a-z0-9:\\-\\[\\]/.!@%#_]+")
private val NON_TEXT_NAME =
    Regex(
        "(?i)(url|uri|href|src|srcset|path|id|key|class|classes|classname|icon|type|variant|color|colour|size|style|mode|method|" +
            "format|locale|lang|slug|route|target|rel|role|kind|status|filename|file|image|thumbnail|email|phone|date|time|tag|font|" +
            "mime|accept|pattern|regex|selector|event|theme|align|position|direction|sort|order|field|column|query|param|endpoint|" +
            "token|code|hash|version|width|height)s?$",
    )
private val TEXT_NAME =
    Regex(
        "(?i)(name|title|label|description|text|message|placeholder|heading|headline|subtitle|caption|summary|alt|tooltip|hint|" +
            "error|content|body|intro|lead|note|question|answer|confirm|empty|greeting|button|action|info|warning|success)",
    )
private val SKIPPED_CALLS =
    setOf(
        "fetch",
        "goto",
        "querySelector",
        "querySelectorAll",
        "getElementById",
        "getElementsByClassName",
        "closest",
        "matches",
        "addEventListener",
        "removeEventListener",
        "dispatchEvent",
        "getItem",
        "setItem",
        "removeItem",
        "get",
        "set",
        "has",
        "delete",
        "append",
        "getAll",
        "includes",
        "startsWith",
        "endsWith",
        "split",
        "join",
        "replace",
        "replaceAll",
        "indexOf",
        "lastIndexOf",
        "match",
        "matchAll",
        "test",
        "padStart",
        "padEnd",
        "localeCompare",
        "matchMedia",
        "require",
        "import",
        "URL",
        "URLSearchParams",
        "Error",
        "TypeError",
        "RegExp",
        "Date",
        "setAttribute",
        "getAttribute",
        "removeAttribute",
        "toggleAttribute",
        "createElement",
        "resolve",
        "localizeHref",
        "setLocale",
        "pushState",
        "replaceState",
        "preloadData",
        "preloadCode",
        "invalidate",
        "postMessage",
        "atob",
        "btoa",
        "encodeURIComponent",
        "decodeURIComponent",
        "assign",
        "open",
        "redirect",
        "toLocaleString",
        "toLocaleDateString",
        "toLocaleTimeString",
    )
private val SKIPPED_CALL_PREFIXES = listOf("console.", "m.", "messages.", "Intl.", "JSON.", "Object.", "Reflect.", "Symbol.")
private val NOT_CALLEES = setOf("if", "for", "while", "switch", "catch", "return", "typeof", "await", "function", "in", "of")
private val BEFORE_SKIPPED =
    setOf("+", "===", "==", "!==", "!=", "|", "&", "case", "from", "import", "in", "instanceof", "typeof", "<", ">")
private val AFTER_SKIPPED = setOf("===", "==", "!==", "!=", "|", "&", ".", "?.", "[", "in", "instanceof", "+=")
private val PUNCTUATION = listOf("===", "!==", "...", "==", "!=", "=>", "++", "--", "+=", "-=", "&&", "||", "??", "?.", "<=", ">=")
private val REGEX_AFTER = setOf("", "(", ",", "=", ":", "[", "!", "&&", "||", "??", "?", "{", "}", ";", "return", "=>", "typeof", "case")

private class Frame(
    val kind: Char,
    val owner: String?,
    val callee: String? = null,
    val index: Boolean = false,
)

private class Literal(
    val end: Int,
    val pieces: List<Pair<Boolean, String>>,
)

private fun unescapeScript(raw: String): String {
    val out = StringBuilder()
    var at = 0
    while (at < raw.length) {
        val char = raw[at++]
        if (char != '\\' || at >= raw.length) {
            out.append(char)
            continue
        }
        when (val escaped = raw[at++]) {
            'n' -> out.append('\n')
            't' -> out.append('\t')
            'r', '\n' -> Unit
            'u' -> {
                val braced = at < raw.length && raw[at] == '{'
                val digits =
                    if (braced) {
                        raw.substring(at + 1, raw.indexOf('}', at).let { if (it < 0) raw.length else it })
                    } else {
                        raw.substring(at, minOf(at + 4, raw.length))
                    }
                val code = digits.toIntOrNull(16)
                if (code == null) {
                    out.append('u')
                } else {
                    out.appendCodePoint(code)
                    at += digits.length + if (braced) 2 else 0
                }
            }
            'x' -> {
                val code = raw.substring(at, minOf(at + 2, raw.length)).toIntOrNull(16)
                if (code == null) {
                    out.append('x')
                } else {
                    out.append(code.toChar())
                    at += 2
                }
            }
            else -> out.append(escaped)
        }
    }
    return out.toString()
}

private fun looksLikeText(
    text: String,
    name: String?,
): Boolean {
    val trimmed = text.trim()
    if (trimmed != text || !SCRIPT_LETTER.containsMatchIn(text) || '{' in text || '}' in text) return false
    if (ADDRESS_LIKE.containsMatchIn(trimmed) || FILE_NAME.matches(trimmed) || CODE_LIKE.containsMatchIn(trimmed)) return false
    if (name != null && NON_TEXT_NAME.containsMatchIn(name)) return false
    val words = trimmed.split(SCRIPT_WHITESPACE)
    if (words.size > 1) return !(words.all { CLASS_WORD.matches(it) } && words.any { '-' in it || ':' in it })
    return name != null && TEXT_NAME.containsMatchIn(name) && trimmed.first().isUpperCase()
}

private class ScriptScanner(
    private val source: String,
    from: Int,
    private val to: Int,
    private val lineAt: (Int) -> Int,
) {
    private val found = mutableListOf<TextCandidate>()
    private val frames = ArrayDeque<Frame>()
    private var at = from
    private var previous = ""
    private var beforePrevious = ""
    private var chain: String? = null
    private var lastIdentifier: String? = null
    private var lastKey: String? = null
    private var declared: String? = null
    private var expectDeclaration = false
    private var pendingName: String? = null

    private fun token(value: String) {
        beforePrevious = previous
        previous = value
    }

    private fun skipTrivia(from: Int): Int {
        var position = from
        while (position < to) {
            position =
                when {
                    source[position].isWhitespace() -> position + 1
                    source.startsWith("//", position) -> source.indexOf('\n', position).let { if (it < 0 || it > to) to else it }
                    source.startsWith("/*", position) -> source.indexOf("*/", position).let { if (it < 0 || it > to) to else it + 2 }
                    else -> return position
                }
        }
        return position
    }

    private fun nextToken(from: Int): String {
        val position = skipTrivia(from)
        if (position >= to) return ""
        if (source[position].isJavaIdentifierStart()) {
            var end = position
            while (end < to && source[end].isJavaIdentifierPart()) end++
            return source.substring(position, end)
        }
        return PUNCTUATION.firstOrNull { source.startsWith(it, position) } ?: source[position].toString()
    }

    private fun readLiteral(open: Int): Literal {
        val quote = source[open]
        val pieces = mutableListOf<Pair<Boolean, String>>()
        val text = StringBuilder()
        var position = open + 1
        while (position < to && source[position] != quote) {
            val char = source[position]
            when {
                char == '\\' -> {
                    text.append(source, position, minOf(position + 2, to))
                    position += 2
                }
                quote == '`' && source.startsWith("\${", position) -> {
                    val close = matchingBraceIn(position + 1)
                    if (text.isNotEmpty()) pieces += false to unescapeScript(text.toString())
                    text.clear()
                    pieces += true to source.substring(position + 2, close)
                    position = close + 1
                }
                char == '\n' && quote != '`' -> return Literal(position, emptyList())
                else -> {
                    text.append(char)
                    position++
                }
            }
        }
        if (text.isNotEmpty()) pieces += false to unescapeScript(text.toString())
        return Literal(minOf(position + 1, to), pieces)
    }

    private fun matchingBraceIn(open: Int): Int {
        var depth = 0
        var position = open
        while (position < to) {
            when (val char = source[position]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return position
                '"', '\'' -> {
                    position++
                    while (position < to && source[position] != char) {
                        if (source[position] == '\\') position++
                        position++
                    }
                }
                '`' -> position = readLiteral(position).end - 1
            }
            position++
        }
        return to - 1
    }

    private fun skippedCall(callee: String?): Boolean =
        callee != null &&
            (callee.substringAfterLast('.') in SKIPPED_CALLS || SKIPPED_CALL_PREFIXES.any { callee.startsWith(it) })

    private fun literalChain(start: Int) {
        val first = readLiteral(start)
        val pieces = first.pieces.toMutableList()
        var end = first.end
        while (true) {
            val plus = skipTrivia(end)
            if (plus >= to || source[plus] != '+' || source.startsWith("++", plus) || source.startsWith("+=", plus)) break
            val operand = skipTrivia(plus + 1)
            if (operand >= to) break
            if (source[operand] in "'\"`") {
                val next = readLiteral(operand)
                pieces += next.pieces
                end = next.end
                continue
            }
            val match = OPERAND.matchAt(source, operand) ?: break
            val after = skipTrivia(match.range.last + 1)
            if (after < to && source[after] in "([`*/%") break
            pieces += true to match.value
            end = match.range.last + 1
        }
        val top = frames.lastOrNull()
        val next = nextToken(end)
        val key = top?.kind == '{' && previous in setOf("{", ",") && next == ":"
        val keep =
            !key &&
                previous !in BEFORE_SKIPPED &&
                next !in AFTER_SKIPPED &&
                top?.index != true &&
                !(top?.kind == '(' && skippedCall(top.callee))
        if (key) lastKey = pieces.filterNot { it.first }.joinToString("") { it.second }
        if (keep) candidate(start, end, pieces, pendingName ?: top?.owner)
        token("string")
        at = end
    }

    private fun candidate(
        start: Int,
        end: Int,
        pieces: List<Pair<Boolean, String>>,
        name: String?,
    ) {
        val literalText = pieces.filterNot { it.first }.joinToString("") { it.second }
        val builder = MessageBuilder()
        pieces.forEach { (expression, value) -> if (expression) builder.expression(value) else builder.raw(value) }
        val message = builder.text.toString()
        if (!SCRIPT_LETTER.containsMatchIn(literalText) || !looksLikeText(message.replace(Regex("\\{[^}]*\\}"), "x"), name)) return
        if ('{' in literalText || '}' in literalText) return
        found += TextCandidate(start, end, lineAt(start), source.substring(start, end), message, builder.parameters, null, inScript = true)
    }

    private fun identifier() {
        var end = at
        while (end < to && source[end].isJavaIdentifierPart()) end++
        val word = source.substring(at, end)
        when {
            word == "const" || word == "let" || word == "var" -> {
                expectDeclaration = true
                declared = null
            }
            expectDeclaration -> {
                declared = word
                expectDeclaration = false
            }
        }
        if (frames.lastOrNull()?.kind == '{' && previous in setOf("{", ",")) lastKey = word
        chain = if (previous == "." || previous == "?.") "$chain.$word" else word
        lastIdentifier = word
        token(word)
        at = end
    }

    private fun previousIsValue(): Boolean =
        previous == ")" ||
            previous == "]" ||
            previous == "string" ||
            (previous.firstOrNull()?.isJavaIdentifierPart() == true && previous !in NOT_CALLEES)

    private fun punctuation() {
        val value = PUNCTUATION.firstOrNull { source.startsWith(it, at) } ?: source[at].toString()
        val top = frames.lastOrNull()
        when (value) {
            "(" -> {
                val callee = if (previous.firstOrNull()?.isJavaIdentifierPart() == true && previous !in NOT_CALLEES) chain else null
                frames += Frame('(', pendingName ?: top?.owner, callee)
                pendingName = null
            }
            "[" -> {
                frames +=
                    if (previousIsValue()) {
                        Frame('[', null, index = true)
                    } else {
                        Frame(
                            '[',
                            pendingName ?: top?.takeIf { it.kind == '[' }?.owner,
                        )
                    }
                pendingName = null
            }
            "{" -> {
                frames += Frame('{', null)
                pendingName = null
            }
            ")", "]", "}" -> {
                frames.removeLastOrNull()
                pendingName = null
            }
            ":" -> if (top?.kind == '{' && beforePrevious in setOf("{", ",")) pendingName = lastKey
            "=" -> {
                val previousIsIdentifier = previous.firstOrNull()?.isJavaIdentifierStart() == true
                pendingName =
                    if (declared != null &&
                        (previous == declared || !previousIsIdentifier || beforePrevious == ":")
                    ) {
                        declared
                    } else {
                        lastIdentifier
                    }
            }
            "," -> pendingName = null
            ";" -> {
                pendingName = null
                declared = null
            }
        }
        token(value)
        at += value.length
    }

    private fun regex() {
        var position = at + 1
        var inClass = false
        while (position < to && source[position] != '\n') {
            val char = source[position]
            when {
                char == '\\' -> position++
                char == '[' -> inClass = true
                char == ']' -> inClass = false
                char == '/' && !inClass -> break
            }
            position++
        }
        position++
        while (position < to && source[position].isLetter()) position++
        token("regex")
        at = position
    }

    fun scan(): List<TextCandidate> {
        while (at < to) {
            val char = source[at]
            when {
                char.isWhitespace() || source.startsWith("//", at) || source.startsWith("/*", at) -> at = maxOf(skipTrivia(at), at + 1)
                char == '\'' || char == '"' || char == '`' -> literalChain(at)
                char == '/' &&
                    (previous in REGEX_AFTER || previous.last().let { !it.isJavaIdentifierPart() && it !in ")]" }) &&
                    previous != "string" &&
                    previous != "regex" -> regex()
                char.isJavaIdentifierStart() -> identifier()
                char.isDigit() -> {
                    while (at < to && (source[at].isLetterOrDigit() || source[at] == '.' || source[at] == '_')) at++
                    token("0")
                }
                else -> punctuation()
            }
        }
        return found
    }
}

internal fun scanScriptTexts(
    source: String,
    from: Int,
    to: Int,
    lineAt: (Int) -> Int,
): List<TextCandidate> = ScriptScanner(source, from, to, lineAt).scan()
