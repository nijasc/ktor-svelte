package io.github.nijasc.ktor.svelte

import io.github.nijasc.ktor.svelte.internal.DeclaredVariable
import io.github.nijasc.ktor.svelte.internal.StartupStep
import io.github.nijasc.ktor.svelte.internal.StartupTiming
import io.github.nijasc.ktor.svelte.internal.WarmUp
import io.github.nijasc.ktor.svelte.internal.dev.declaredJson
import io.github.nijasc.ktor.svelte.internal.dev.devAppJson
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class DevDashboardTest {
    private fun app(
        configure: SvelteConfig.() -> Unit = {},
        block: suspend ApplicationTestBuilder.() -> Unit,
    ) = testApplication {
        application {
            install(Svelte) {
                dev {
                    url = "http://127.0.0.1:1"
                    mode = DevMode.Always
                }
                configure()
            }
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.json(path: String): JsonObject {
        val response = client.get(path)
        assertEquals(HttpStatusCode.OK, response.status, path)
        assertEquals("no-store", response.headers[HttpHeaders.CacheControl], path)
        assertContains(response.headers[HttpHeaders.ContentType].orEmpty(), "application/json", message = path)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    @Test
    fun `the dashboard page and its script are served to this machine without caching`() =
        app {
            val page = client.get("/_ktor-svelte/dev")
            assertEquals(HttpStatusCode.OK, page.status)
            assertContains(page.headers[HttpHeaders.ContentType].orEmpty(), "text/html")
            assertEquals("no-store", page.headers[HttpHeaders.CacheControl])
            assertContains(page.headers["Content-Security-Policy"].orEmpty(), "script-src 'self'")
            val html = page.bodyAsText()
            assertContains(html, "<title>ktor-svelte dev dashboard</title>")
            assertContains(html, "<script type=\"module\" src=\"/_ktor-svelte/dev/dashboard.js\"></script>")

            val script = client.get("/_ktor-svelte/dev/dashboard.js")
            assertEquals(HttpStatusCode.OK, script.status)
            assertContains(script.headers[HttpHeaders.ContentType].orEmpty(), "javascript")
            assertEquals("no-store", script.headers[HttpHeaders.CacheControl])
            assertContains(script.bodyAsText(), "defineSection")
        }

    @Test
    fun `other machines get no dashboard and none of its data`() =
        app {
            listOf("", "/", "/dashboard.js", "/config", "/app", "/frontend").forEach { suffix ->
                val remote = client.get("/_ktor-svelte/dev$suffix") { header(HttpHeaders.XForwardedFor, "203.0.113.9") }
                assertEquals(HttpStatusCode.Forbidden, remote.status, suffix)
            }
        }

    @Test
    fun `the dashboard only exists while the dev panel runs`() {
        testApplication {
            application {
                install(Svelte) {
                    dev {
                        url = "http://127.0.0.1:1"
                        mode = DevMode.Never
                    }
                }
            }
            assertFalse("dev dashboard" in client.get("/_ktor-svelte/dev").bodyAsText())
            assertFalse("defineSection" in client.get("/_ktor-svelte/dev/dashboard.js").bodyAsText())
        }
        app({ dev { panel = false } }) {
            assertFalse("dev dashboard" in client.get("/_ktor-svelte/dev").bodyAsText())
        }
    }

    @Test
    fun `the overlay links to the dashboard`() =
        app {
            assertContains(client.get("/_ktor-svelte/dev/client.js").bodyAsText(), "href=\"/_ktor-svelte/dev\" target=\"_blank\"")
        }

    @Test
    fun `the config has every setting next to its default, with secrets hidden`() =
        app({
            apiPrefixes("/rest")
            siteUrl = "https://admin:hunter2@example.com"
        }) {
            val config = json("/_ktor-svelte/dev/config")
            val settings = config.getValue("settings").jsonObject
            val defaults = config.getValue("defaults").jsonObject
            assertEquals(
                "/rest",
                settings
                    .getValue("apiPrefixes")
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
            assertEquals(
                "/api",
                defaults
                    .getValue("apiPrefixes")
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
            assertEquals("https://admin:***@example.com", settings.getValue("siteUrl").jsonPrimitive.content)
            assertEquals(
                "http://127.0.0.1:1",
                settings
                    .getValue("dev")
                    .jsonObject
                    .getValue("url")
                    .jsonPrimitive.content,
            )
            assertFalse(config.getValue("publicConfig").jsonPrimitive.boolean)
            assertTrue("developmentMode" in config)
        }

    @Test
    fun `the app view lists warm-up paths, slow calls and the startup timing`() =
        testApplication {
            serverConfig { developmentMode = true }
            application {
                install(Svelte) {
                    dev {
                        url = "http://127.0.0.1:1"
                        mode = DevMode.Always
                        slowApiCall = 20.milliseconds
                    }
                    warmUp("/api/fast")
                }
                routing {
                    get("/api/slow") {
                        delay(40)
                        call.respondText("done")
                    }
                    get("/api/fast") { call.respondText("done") }
                }
            }
            client.get("/api/slow")
            client.get("/api/fast")
            val app = json("/_ktor-svelte/dev/app")
            assertTrue(
                app
                    .getValue("startup")
                    .jsonObject
                    .getValue("enabled")
                    .jsonPrimitive.boolean,
            )
            assertEquals(
                "/api/fast",
                app
                    .getValue("warmUp")
                    .jsonObject
                    .getValue("paths")
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
            val slow = app.getValue("slowCalls").jsonObject
            assertEquals("20ms", slow.getValue("threshold").jsonPrimitive.content)
            val call =
                slow
                    .getValue("calls")
                    .jsonArray
                    .single()
                    .jsonObject
            assertEquals("GET", call.getValue("method").jsonPrimitive.content)
            assertEquals("/api/slow", call.getValue("path").jsonPrimitive.content)
            assertTrue(call.getValue("ms").jsonPrimitive.long >= 40)
            assertEquals(
                "DevDashboardTest.kt",
                call
                    .getValue("source")
                    .jsonObject
                    .getValue("file")
                    .jsonPrimitive.content
                    .substringAfterLast('/'),
            )
            assertEquals(0, app.getValue("guards").jsonArray.size)
        }

    @Test
    fun `the app view shows the startup phases, guards and permissions`() {
        val timing = StartupTiming(jvmStarted = 1_000, installStarted = 1_800).apply { installEnded = 1_900 }
        timing.ready = 2_400
        val json =
            devAppJson(
                timing,
                listOf(StartupStep("Database", 100), StartupStep("Migrations", 300)),
                WarmUp(emptyList()),
                null,
                mapOf("/about" to "about.html"),
                listOf(PageGuard("/settings", null), PageGuard("/admin", DashboardPermission.Manage)),
                listOf("Manage"),
                "/api/me",
                "/login",
            )
        val startup = json.getValue("startup").jsonObject
        assertEquals(1_400, startup.getValue("totalMs").jsonPrimitive.int)
        val phases =
            startup.getValue("phases").jsonArray.map {
                it.jsonObject
                    .getValue("ms")
                    .jsonPrimitive.int
            }
        assertEquals(listOf(800, 100, 500), phases)
        assertEquals(
            "Migrations",
            startup
                .getValue("steps")
                .jsonArray
                .first()
                .jsonObject
                .getValue("name")
                .jsonPrimitive.content,
        )
        assertNull(
            json
                .getValue("slowCalls")
                .jsonObject
                .getValue("threshold")
                .jsonPrimitive.contentOrNull,
        )
        val guards = json.getValue("guards").jsonArray.map { it.jsonObject }
        assertEquals("/settings", guards[0].getValue("page").jsonPrimitive.content)
        assertNull(guards[0].getValue("permission").jsonPrimitive.contentOrNull)
        assertEquals("Manage", guards[1].getValue("permission").jsonPrimitive.content)
        assertEquals(
            "about.html",
            json
                .getValue("shadowedPages")
                .jsonArray
                .single()
                .jsonObject
                .getValue("page")
                .jsonPrimitive.content,
        )
        assertEquals("/api/me", json.getValue("currentUser").jsonPrimitive.content)
        assertEquals("/login", json.getValue("loginPage").jsonPrimitive.content)
    }

    @Test
    fun `the frontend view has the mounted frontends, libraries and TypeScript generation`() =
        app({
            frontend("/admin") { devUrl = "http://127.0.0.1:2" }
        }) {
            val frontend = json("/_ktor-svelte/dev/frontend")
            val frontends = frontend.getValue("frontends").jsonArray.map { it.jsonObject }
            assertEquals(listOf("/", "/admin"), frontends.map { it.getValue("prefix").jsonPrimitive.content })
            assertEquals("http://127.0.0.1:2", frontends[1].getValue("devUrl").jsonPrimitive.content)
            assertTrue(frontends[1].getValue("proxied").jsonPrimitive.boolean)
            assertEquals(
                0,
                frontend
                    .getValue("i18n")
                    .jsonObject
                    .getValue("locales")
                    .jsonArray.size,
            )
            assertEquals(0, frontend.getValue("icons").jsonArray.size)
            assertFalse(
                frontend
                    .getValue("typescript")
                    .jsonObject
                    .getValue("enabled")
                    .jsonPrimitive.boolean,
            )
        }

    @Test
    fun `declared variables come with their description, and secrets never show`() {
        val declared =
            listOf(
                DeclaredVariable("APP_NAME", "Name shown in the title", "text", false, "Demo", null, false),
                DeclaredVariable("MAIL_KEY", "Key for the mail service", "text", true, null, null, true),
                DeclaredVariable("DATABASE_URL", "JDBC URL", "text", true, null, "jdbc:h2:mem:app", false),
            )
        val rows =
            declaredJson(declared, mapOf("MAIL_KEY" to "sk-live", "DATABASE_URL" to "postgres://app:pw@db/app"), emptySet())
                .map { it.jsonObject }
        assertFalse(rows[0].getValue("set").jsonPrimitive.boolean)
        assertEquals("Demo", rows[0].getValue("default").jsonPrimitive.content)
        assertEquals("Name shown in the title", rows[0].getValue("description").jsonPrimitive.content)
        assertEquals("***", rows[1].getValue("value").jsonPrimitive.content)
        assertTrue(rows[1].getValue("secret").jsonPrimitive.boolean)
        assertEquals("postgres://app:***@db/app", rows[2].getValue("value").jsonPrimitive.content)
        assertTrue(rows[2].getValue("required").jsonPrimitive.boolean)
    }

    @Test
    fun `defaults and examples of secret-looking variables are hidden too`() {
        val declared =
            listOf(
                DeclaredVariable("DB_PASSWORD", "Database password", "text", false, "devpass", null, false),
                DeclaredVariable("DATABASE_URL", "JDBC URL", "text", true, null, "postgres://app:pw@db/app", false),
            )
        val rows = declaredJson(declared, emptyMap(), emptySet()).map { it.jsonObject }
        assertEquals("***", rows[0].getValue("default").jsonPrimitive.content)
        assertEquals("postgres://app:***@db/app", rows[1].getValue("example").jsonPrimitive.content)
    }

    @Test
    fun `a trailing slash leads to the dashboard`() =
        app {
            val response = createClient { followRedirects = false }.get("/_ktor-svelte/dev/")
            assertEquals(HttpStatusCode.PermanentRedirect, response.status)
            assertEquals("/_ktor-svelte/dev", response.headers[HttpHeaders.Location])
        }

    @Test
    fun `the environment view starts with the declared variables`() =
        app {
            val environment = json("/_ktor-svelte/dev/environment")
            assertTrue("declared" in environment)
            assertEquals(3, environment.getValue("groups").jsonArray.size)
        }
}

private enum class DashboardPermission { Manage }
