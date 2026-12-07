package io.github.nijasc.ktor.svelte.internal.dev

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

private val MESSAGE_KEY = Regex("[A-Za-z][A-Za-z0-9_-]*")
private val PARAMETER_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
private val PLURAL_HEAD = Regex("^\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*,\\s*plural\\s*,(.*)$", RegexOption.DOT_MATCHES_ALL)
private val INDENT = Regex("\\n([ \\t]+)\"")
private const val DEFAULT_INDENT = "  "

internal class MessageShape(
    val names: List<String>,
    val counts: Set<String>,
    val problems: List<String>,
)

internal fun isMessageKey(key: String): Boolean = MESSAGE_KEY.matches(key)

internal fun messageFunctionName(key: String): String =
    key
        .split('-', '_')
        .filter { it.isNotEmpty() }
        .mapIndexed { index, part ->
            if (index ==
                0
            ) {
                part.replaceFirstChar { it.lowercase() }
            } else {
                part.replaceFirstChar { it.uppercase() }
            }
        }.joinToString("")

private fun closingBrace(
    text: String,
    open: Int,
): Int {
    var depth = 0
    for (at in open until text.length) {
        if (text[at] == '{') {
            depth++
        } else if (text[at] == '}' && --depth == 0) {
            return at
        }
    }
    return -1
}

private fun pluralForms(body: String): Map<String, String>? {
    val forms = linkedMapOf<String, String>()
    var at = 0
    while (at < body.length) {
        val open = body.indexOf('{', at)
        if (open < 0) return forms.takeIf { body.substring(at).isBlank() }
        val close = closingBrace(body, open)
        if (close < 0) return null
        forms[body.substring(at, open).trim()] = body.substring(open + 1, close)
        at = close + 1
    }
    return forms
}

internal fun messageShape(text: String): MessageShape {
    val names = linkedSetOf<String>()
    val counts = linkedSetOf<String>()
    val problems = mutableListOf<String>()

    fun walk(part: String) {
        var at = 0
        while (at < part.length) {
            val open = part.indexOf('{', at)
            if (open < 0) return
            val close = closingBrace(part, open)
            if (close < 0) {
                problems += "has a { that is never closed"
                return
            }
            val inner = part.substring(open + 1, close)
            val plural = PLURAL_HEAD.find(inner)
            if (plural != null) {
                val name = plural.groupValues[1]
                names += name
                counts += name
                val forms = pluralForms(plural.groupValues[2])
                if (forms == null) {
                    problems += "has a plural for '$name' that cannot be read"
                } else {
                    if ("other" !in forms) problems += "has a plural for '$name' without the form 'other'"
                    forms.values.forEach(::walk)
                }
            } else if (PARAMETER_NAME.matches(inner.trim())) {
                names += inner.trim()
            }
            at = close + 1
        }
    }
    walk(text)
    return MessageShape(names.toList(), counts, problems)
}

internal class LocaleFile(
    val locale: String,
    val file: File,
    val exists: Boolean,
    val messages: LinkedHashMap<String, String>,
    val problem: String?,
)

internal fun readLocaleFile(
    locale: String,
    file: File,
): LocaleFile {
    if (!file.isFile) return LocaleFile(locale, file, false, linkedMapOf(), null)
    val parsed = runCatching { Json.parseToJsonElement(file.readText()) }.getOrNull()
    if (parsed !is JsonObject) return LocaleFile(locale, file, true, linkedMapOf(), "${file.name} is not one JSON object.")
    val messages = linkedMapOf<String, String>()
    parsed.forEach { (key, value) -> messages[key] = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: value.toString() }
    return LocaleFile(locale, file, true, messages, null)
}

internal fun messageFileText(
    messages: Map<String, String>,
    indent: String = DEFAULT_INDENT,
): String {
    if (messages.isEmpty()) return "{}\n"
    return messages.entries.joinToString(",\n", "{\n", "\n}\n") { (key, value) -> "$indent${JsonPrimitive(key)}: ${JsonPrimitive(value)}" }
}

internal fun writeLocaleFile(
    file: File,
    messages: Map<String, String>,
) {
    val indent = if (file.isFile) INDENT.find(file.readText())?.groupValues?.get(1) ?: DEFAULT_INDENT else DEFAULT_INDENT
    file.parentFile?.mkdirs()
    val text = messageFileText(messages, indent)
    if (file.isFile && file.readText() == text) return
    file.writeText(text)
}

internal fun insertMessage(
    messages: LinkedHashMap<String, String>,
    key: String,
    value: String,
): LinkedHashMap<String, String> {
    if (key in messages) return LinkedHashMap(messages).also { it[key] = value }
    val keys = messages.keys.toList()
    val sorted = keys.size > 1 && keys.zipWithNext().all { (a, b) -> a <= b }
    if (!sorted) return LinkedHashMap(messages).also { it[key] = value }
    val result = linkedMapOf<String, String>()
    var placed = false
    messages.forEach { (existing, text) ->
        if (!placed && key < existing) {
            result[key] = value
            placed = true
        }
        result[existing] = text
    }
    if (!placed) result[key] = value
    return result
}
