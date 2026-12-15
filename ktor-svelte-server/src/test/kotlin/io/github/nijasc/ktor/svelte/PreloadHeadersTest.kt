package io.github.nijasc.ktor.svelte

import io.github.nijasc.ktor.svelte.internal.assets.MAX_LINK_HEADER_LENGTH
import io.github.nijasc.ktor.svelte.internal.assets.linkHeader
import io.github.nijasc.ktor.svelte.internal.assets.pageHints
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreloadHeadersTest {
    private val page =
        """
        <!doctype html><html><head>
        <link href="./_app/immutable/entry/start.abc.js" rel="modulepreload">
        <link href="./_app/immutable/assets/0.def.css" rel="stylesheet">
        <link rel="preload" as="font" type="font/woff2" href="/_app/immutable/assets/inter.ghi.woff2" crossorigin>
        <link rel="icon" href="./favicon.png">
        <link rel="stylesheet" href="https://fonts.example.com/inter.css">
        </head><body><link href="./_app/late.js" rel="modulepreload"></body></html>
        """.trimIndent()

    private fun withBuild(
        config: SvelteConfig.() -> Unit = {},
        development: Boolean = false,
        block: suspend ApplicationTestBuilder.(java.nio.file.Path) -> Unit,
    ) = testApplication {
        serverConfig { developmentMode = development }
        val build =
            fixtureBuild(
                mapOf(
                    "index.html" to page,
                    "docs/index.html" to page.replace("./_app", "../_app"),
                    "200.html" to "<head><link href=\"/_app/immutable/entry/start.abc.js\" rel=\"modulepreload\"></head>",
                    "404.html" to "<h1>missing</h1>",
                    "_app/immutable/entry/start.abc.js" to "export {}",
                ),
            )
        application {
            install(Svelte) {
                source = SvelteSource.Directory(build)
                dev { mode = DevMode.Never }
                config()
            }
        }
        block(build)
    }

    @Test
    fun `pages announce their styles, fonts and modules in a Link header`() =
        withBuild {
            assertEquals(
                "</_app/immutable/assets/0.def.css>; rel=preload; as=style, " +
                    "</_app/immutable/assets/inter.ghi.woff2>; rel=preload; as=font; type=\"font/woff2\"; crossorigin, " +
                    "</_app/immutable/entry/start.abc.js>; rel=modulepreload",
                client.get("/").headers[HttpHeaders.Link],
            )
        }

    @Test
    fun `relative links resolve against the page and the fallback keeps its absolute ones`() =
        withBuild {
            assertTrue(client.get("/docs/").headers[HttpHeaders.Link]!!.startsWith("</_app/immutable/assets/0.def.css>"))
            val fallback = client.get("/some/client/route")
            assertEquals(HttpStatusCode.OK, fallback.status)
            assertEquals("</_app/immutable/entry/start.abc.js>; rel=modulepreload", fallback.headers[HttpHeaders.Link])
        }

    @Test
    fun `files and pages without hints get no header`() =
        withBuild {
            assertNull(client.get("/_app/immutable/entry/start.abc.js").headers[HttpHeaders.Link])
            assertNull(client.get("/missing.png").headers[HttpHeaders.Link])
        }

    @Test
    fun `a rebuilt page announces its new files`() =
        withBuild(development = true) { build ->
            client.get("/")
            build.resolve("index.html").writeText("<head><link href=\"./_app/next.js\" rel=\"modulepreload\"></head>")
            assertEquals("</_app/next.js>; rel=modulepreload", client.get("/").headers[HttpHeaders.Link])
        }

    @Test
    fun `the header can be turned off`() =
        withBuild({ preloadHeaders = false }) {
            assertNull(client.get("/").headers[HttpHeaders.Link])
        }

    @Test
    fun `the header stays below the size proxies accept`() {
        val many = (1..200).joinToString("") { "<link href=\"./_app/immutable/chunks/chunk-$it.js\" rel=\"modulepreload\">" }
        val header = linkHeader(pageHints("<head>$many</head>"), "/")!!
        assertTrue(header.length <= MAX_LINK_HEADER_LENGTH)
        assertTrue(header.startsWith("</_app/immutable/chunks/chunk-1.js>; rel=modulepreload, "))
    }

    @Test
    fun `hrefs that could break the header are left out`() {
        val html = "<head><link href=\"./a,b.js\" rel=\"modulepreload\"><link href=\"./a>b.js\" rel=\"modulepreload\"></head>"
        assertEquals(emptyList(), pageHints(html))
    }
}
