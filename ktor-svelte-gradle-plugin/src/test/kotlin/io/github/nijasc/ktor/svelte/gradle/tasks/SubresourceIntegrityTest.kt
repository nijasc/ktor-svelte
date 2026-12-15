package io.github.nijasc.ktor.svelte.gradle.tasks

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubresourceIntegrityTest {
    private val known = mapOf("_app/a.js" to "sha384-A", "_app/b.css" to "sha384-B", "_app/f.woff2" to "sha384-F")

    @Test
    fun `references resolve to build paths from the page they are in`() {
        assertEquals("_app/a.js", buildPath("index.html", "./_app/a.js", null))
        assertEquals("_app/a.js", buildPath("docs/index.html", "../_app/a.js", null))
        assertEquals("_app/a.js", buildPath("docs/index.html", "/_app/a.js", null))
        assertEquals("_app/a.js", buildPath("index.html", "/admin/_app/a.js?v=1", "/admin"))
        assertNull(buildPath("index.html", "/_app/a.js", "/admin"))
        assertNull(buildPath("index.html", "https://cdn.example.com/a.js", null))
        assertNull(buildPath("index.html", "//cdn.example.com/a.js", null))
    }

    @Test
    fun `stylesheets, preloads and module scripts get their hash`() {
        val html =
            "<link href=\"./_app/a.js\" rel=\"modulepreload\">" +
                "<link rel=\"stylesheet\" href=\"./_app/b.css\"/>" +
                "<link rel=\"preload\" as=\"font\" href=\"/_app/f.woff2\" crossorigin>" +
                "<script type=\"module\" src=\"./_app/a.js\"></script>"
        assertEquals(
            "<link href=\"./_app/a.js\" rel=\"modulepreload\" integrity=\"sha384-A\">" +
                "<link rel=\"stylesheet\" href=\"./_app/b.css\" integrity=\"sha384-B\"/>" +
                "<link rel=\"preload\" as=\"font\" href=\"/_app/f.woff2\" crossorigin integrity=\"sha384-F\">" +
                "<script type=\"module\" src=\"./_app/a.js\" integrity=\"sha384-A\"></script>",
            withIntegrity("index.html", html, null, known::get),
        )
    }

    @Test
    fun `other links, inline scripts, unknown files and existing hashes stay as they are`() {
        val html =
            "<link rel=\"icon\" href=\"./_app/a.js\">" +
                "<script>import('./_app/a.js')</script>" +
                "<link rel=\"modulepreload\" href=\"./_app/missing.js\">" +
                "<link rel=\"modulepreload\" href=\"./_app/a.js\" integrity=\"sha384-own\">" +
                "<link rel=\"stylesheet\" href=\"https://fonts.example.com/b.css\">"
        assertEquals(html, withIntegrity("index.html", html, null, known::get))
    }
}
