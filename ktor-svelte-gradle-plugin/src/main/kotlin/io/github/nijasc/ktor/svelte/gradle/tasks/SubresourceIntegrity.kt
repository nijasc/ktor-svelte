package io.github.nijasc.ktor.svelte.gradle.tasks

import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Base64

private val LOADING_ELEMENT =
    Regex("""<(link|script)\b((?:[^>"']|"[^"]*"|'[^']*')*?)(\s*/?)>""", RegexOption.IGNORE_CASE)
private val ATTRIBUTE = Regex("""([a-zA-Z-]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?""")
private val CHECKED_RELS = setOf("stylesheet", "modulepreload", "preload")

internal fun sha384Integrity(file: File): String {
    val digest = MessageDigest.getInstance("SHA-384")
    file.inputStream().use { stream ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return "sha384-${Base64.getEncoder().encodeToString(digest.digest())}"
}

internal fun withIntegrity(
    pagePath: String,
    html: String,
    basePath: String?,
    integrityOf: (String) -> String?,
): String =
    LOADING_ELEMENT.replace(html) { element ->
        val attributes = attributesOf(element.groupValues[2])
        if ("integrity" in attributes) return@replace element.value
        val reference =
            when (element.groupValues[1].lowercase()) {
                "link" -> attributes["href"]?.takeIf { attributes["rel"]?.lowercase()?.trim() in CHECKED_RELS }
                else -> attributes["src"]
            } ?: return@replace element.value
        val integrity =
            buildPath(pagePath, reference, basePath)?.let(integrityOf) ?: return@replace element.value
        "<${element.groupValues[1]}${element.groupValues[2]} integrity=\"$integrity\"${element.groupValues[3]}>"
    }

private fun attributesOf(source: String): Map<String, String> =
    ATTRIBUTE
        .findAll(source)
        .associate { match ->
            val value =
                match.groupValues
                    .drop(2)
                    .firstOrNull { it.isNotEmpty() }
                    .orEmpty()
            match.groupValues[1].lowercase() to value
        }

internal fun buildPath(
    pagePath: String,
    reference: String,
    basePath: String?,
): String? {
    val href = reference.substringBefore('#').substringBefore('?')
    if (href.isEmpty() || href.startsWith("//") || ':' in href.substringBefore('/')) return null
    val resolved = runCatching { URI("http://host/").resolve(pagePath).resolve(href).path }.getOrNull() ?: return null
    if (!href.startsWith("/")) return resolved.removePrefix("/")
    val base = basePath?.trimEnd('/').orEmpty()
    if (base.isNotEmpty() && !resolved.startsWith("$base/")) return null
    return resolved.removePrefix(base).removePrefix("/")
}
