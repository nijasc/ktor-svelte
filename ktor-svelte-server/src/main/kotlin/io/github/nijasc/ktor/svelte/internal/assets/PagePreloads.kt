package io.github.nijasc.ktor.svelte.internal.assets

import java.net.URI
import java.util.concurrent.ConcurrentHashMap

internal const val MAX_LINK_HEADER_LENGTH = 2048

private val LINK_ELEMENT = Regex("""<link\b((?:[^>"']|"[^"]*"|'[^']*')*)>""", RegexOption.IGNORE_CASE)
private val ATTRIBUTE = Regex("""([a-zA-Z-]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?""")
private val SAFE_HREF = Regex("""[A-Za-z0-9._~!$&'()*+=:@/%-]+""")
private val SAFE_TOKEN = Regex("""[A-Za-z0-9/+.-]+""")
private val PRELOADABLE_AS = setOf("font", "style", "script", "image", "fetch")

internal data class PageHint(
    val href: String,
    val parameters: String,
)

internal fun pageHints(html: String): List<PageHint> {
    val styles = mutableListOf<PageHint>()
    val preloads = mutableListOf<PageHint>()
    val modules = mutableListOf<PageHint>()
    LINK_ELEMENT.findAll(html.substringBefore("</head>")).forEach { element ->
        val attributes = attributesOf(element.groupValues[1])
        val href = attributes["href"]?.takeIf { isSameOriginPath(it) } ?: return@forEach
        when (attributes["rel"]?.lowercase()?.trim()) {
            "stylesheet" -> styles += PageHint(href, "rel=preload; as=style")
            "modulepreload" -> modules += PageHint(href, "rel=modulepreload")
            "preload" -> preloadHint(href, attributes)?.let(preloads::add)
        }
    }
    return (styles + preloads + modules).distinctBy { it.href }
}

private fun preloadHint(
    href: String,
    attributes: Map<String, String>,
): PageHint? {
    val kind = attributes["as"]?.lowercase()?.takeIf { it in PRELOADABLE_AS } ?: return null
    val parameters = StringBuilder("rel=preload; as=$kind")
    attributes["type"]?.takeIf { SAFE_TOKEN.matches(it) }?.let { parameters.append("; type=\"$it\"") }
    if ("crossorigin" in attributes) parameters.append("; crossorigin")
    return PageHint(href, parameters.toString())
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

private fun isSameOriginPath(href: String): Boolean = SAFE_HREF.matches(href) && !href.startsWith("//") && ':' !in href.substringBefore('/')

internal fun linkHeader(
    hints: List<PageHint>,
    requestPath: String,
): String? {
    val base = runCatching { URI("http://host$requestPath") }.getOrNull() ?: return null
    val header = StringBuilder()
    for (hint in hints) {
        val path = runCatching { base.resolve(hint.href).rawPath }.getOrNull() ?: continue
        val value = "<$path>; ${hint.parameters}"
        val next = if (header.isEmpty()) value.length else header.length + 2 + value.length
        if (next > MAX_LINK_HEADER_LENGTH) break
        if (header.isNotEmpty()) header.append(", ")
        header.append(value)
    }
    return header.takeIf { it.isNotEmpty() }?.toString()
}

internal class PagePreloads(
    private val store: AssetStore,
) {
    private val cache = ConcurrentHashMap<String, CachedHints>()

    fun headerFor(
        path: String,
        entry: ManifestEntry,
        requestPath: String,
    ): String? = linkHeader(hintsFor(path, entry), requestPath)

    private fun hintsFor(
        path: String,
        entry: ManifestEntry,
    ): List<PageHint> {
        cache[path]?.takeIf { it.contentHash == entry.hash }?.let { return it.hints }
        val hints = pageHints(store.open(path)?.use { it.readBytes().decodeToString() }.orEmpty())
        cache[path] = CachedHints(entry.hash, hints)
        return hints
    }

    private class CachedHints(
        val contentHash: String,
        val hints: List<PageHint>,
    )
}
