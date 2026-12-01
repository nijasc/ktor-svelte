package io.github.nijasc.ktor.svelte.internal.dev

import io.github.nijasc.ktor.svelte.PageGuard
import io.github.nijasc.ktor.svelte.SvelteConfig
import io.github.nijasc.ktor.svelte.internal.DeclaredVariable
import io.github.nijasc.ktor.svelte.internal.LibraryConfig
import io.github.nijasc.ktor.svelte.internal.StartupStep
import io.github.nijasc.ktor.svelte.internal.StartupTiming
import io.github.nijasc.ktor.svelte.internal.WarmUp
import io.github.nijasc.ktor.svelte.internal.configReport
import io.github.nijasc.ktor.svelte.internal.typescript.TypeScriptRun
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val DEV_DASHBOARD_PATH = "/_ktor-svelte/dev"
internal const val DEV_DASHBOARD_SCRIPT_PATH = "/_ktor-svelte/dev/dashboard.js"
internal const val DEV_CONFIG_PATH = "/_ktor-svelte/dev/config"
internal const val DEV_APP_PATH = "/_ktor-svelte/dev/app"
internal const val DEV_FRONTEND_PATH = "/_ktor-svelte/dev/frontend"
private const val DEV_REFUSED_MESSAGE = "The ktor-svelte dev client only answers this machine."
private const val DASHBOARD_POLICY =
    "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src * data: blob:; " +
        "frame-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"

private fun devResource(name: String): String =
    DevProxy::class.java.getResource(name)?.readText()
        ?: error("ktor-svelte is missing its dev dashboard file $name. The JAR may be damaged.")

private val dashboardPage: String by lazy { devResource("dashboard.html") }
private val dashboardScript: String by lazy { devResource("dashboard.js") }
private val defaultSettings: JsonObject by lazy { configReport(SvelteConfig()) }

internal class DevDashboardSources(
    val config: () -> JsonObject,
    val app: () -> JsonObject,
    val frontend: () -> JsonObject,
)

internal class FrontendRow(
    val name: String,
    val prefix: String,
    val devUrl: String?,
    val proxied: Boolean,
    val files: Int?,
)

private suspend fun refusedRemote(
    call: ApplicationCall,
    allowRemote: Boolean,
): Boolean {
    if (allowRemote || isLocalCall(call)) return false
    call.respondText(DEV_REFUSED_MESSAGE, status = HttpStatusCode.Forbidden)
    return true
}

internal fun Route.devDashboardRoutes(
    allowRemote: Boolean,
    sources: DevDashboardSources,
) {
    get(DEV_DASHBOARD_PATH) {
        if (refusedRemote(call, allowRemote)) return@get
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.response.header("Content-Security-Policy", DASHBOARD_POLICY)
        call.response.header("Referrer-Policy", "no-referrer")
        call.respondText(dashboardPage, ContentType.Text.Html)
    }
    get("$DEV_DASHBOARD_PATH/") {
        if (refusedRemote(call, allowRemote)) return@get
        call.response.header(HttpHeaders.Location, DEV_DASHBOARD_PATH)
        call.respond(HttpStatusCode.PermanentRedirect)
    }
    get(DEV_DASHBOARD_SCRIPT_PATH) {
        if (refusedRemote(call, allowRemote)) return@get
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respondText(dashboardScript, ContentType.Text.JavaScript)
    }
    val views = listOf(DEV_CONFIG_PATH to sources.config, DEV_APP_PATH to sources.app, DEV_FRONTEND_PATH to sources.frontend)
    views.forEach { (path, source) ->
        get(path) {
            if (refusedRemote(call, allowRemote)) return@get
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(source().toString(), ContentType.Application.Json)
        }
    }
}

private fun maskSecrets(
    element: JsonElement,
    name: String = "",
): JsonElement =
    when (element) {
        is JsonObject -> JsonObject(element.mapValues { (key, value) -> maskSecrets(value, key) })
        is JsonArray -> JsonArray(element.map { maskSecrets(it, name) })
        is JsonPrimitive -> if (element.isString) JsonPrimitive(maskedSetting(name, element.content).value) else element
    }

internal fun devConfigJson(
    config: SvelteConfig,
    developmentMode: Boolean,
): JsonObject =
    buildJsonObject {
        put("developmentMode", developmentMode)
        put("settings", maskSecrets(configReport(config)))
        put("defaults", defaultSettings)
        put("publicConfig", config.publicConfigProvider != null)
    }

private fun stepsJson(steps: List<StartupStep>): JsonArray =
    JsonArray(
        steps.map { step ->
            buildJsonObject {
                put("name", step.name)
                put("ms", step.millis)
            }
        },
    )

internal fun devAppJson(
    startup: StartupTiming?,
    steps: List<StartupStep>,
    warmUp: WarmUp,
    slowCalls: SlowCallLog?,
    shadowed: Map<String, String>,
    guards: List<PageGuard>,
    permissions: List<String>,
    currentUserPath: String?,
    loginPage: String?,
): JsonObject =
    buildJsonObject {
        putJsonObject("startup") {
            val ready = startup?.ready
            put("enabled", startup != null)
            if (startup != null && ready != null) {
                put("totalMs", startup.totalMillis(ready))
                put("phases", stepsJson(startup.phases(ready)))
                put("steps", stepsJson(steps.sortedByDescending { it.millis }))
            }
        }
        putJsonObject("warmUp") {
            putJsonArray("paths") { warmUp.paths.forEach { add(JsonPrimitive(it)) } }
            put("done", warmUp.done)
            warmUp.millis?.let { put("ms", it) }
            putJsonArray("results") {
                warmUp.results.forEach { result ->
                    addJsonObject {
                        put("path", result.path)
                        put("status", result.status)
                        put("problem", result.problem)
                    }
                }
            }
        }
        putJsonObject("slowCalls") {
            put("threshold", slowCalls?.thresholdText)
            put("calls", JsonArray(slowCalls?.recent().orEmpty()))
        }
        putJsonArray("shadowedPages") {
            shadowed.forEach { (route, page) ->
                addJsonObject {
                    put("route", route)
                    put("page", page)
                }
            }
        }
        putJsonArray("guards") {
            guards.forEach { guard ->
                addJsonObject {
                    put("page", guard.page)
                    put("permission", guard.permission?.name)
                }
            }
        }
        putJsonArray("permissions") { permissions.forEach { add(JsonPrimitive(it)) } }
        put("currentUser", currentUserPath)
        put("loginPage", loginPage)
    }

internal fun devFrontendJson(
    libraries: LibraryConfig,
    icons: List<String>,
    generateTs: Boolean,
    runs: List<TypeScriptRun>,
    frontends: List<FrontendRow>,
    compileErrorsWatched: Boolean,
): JsonObject =
    buildJsonObject {
        putJsonObject("i18n") {
            putJsonArray("locales") { libraries.locales.forEach { add(JsonPrimitive(it)) } }
            put("default", libraries.defaultLocale)
            put("urlPrefix", libraries.usesUrlPrefix)
        }
        putJsonObject("themes") {
            putJsonArray("names") { libraries.themes.forEach { add(JsonPrimitive(it)) } }
            put("default", libraries.defaultTheme)
        }
        putJsonArray("icons") { icons.forEach { add(JsonPrimitive(it)) } }
        putJsonObject("typescript") {
            put("enabled", generateTs)
            putJsonArray("runs") {
                runs.forEach { run ->
                    addJsonObject {
                        put("output", run.output)
                        put("at", run.at)
                        put("succeeded", run.succeeded)
                        putJsonArray("changed") { run.changed.forEach { add(JsonPrimitive(it)) } }
                        put("problem", run.problem)
                    }
                }
            }
        }
        putJsonArray("frontends") {
            frontends.forEach { frontend ->
                addJsonObject {
                    put("name", frontend.name)
                    put("prefix", frontend.prefix)
                    put("devUrl", frontend.devUrl)
                    put("proxied", frontend.proxied)
                    put("files", frontend.files)
                }
            }
        }
        put("compileErrorsWatched", compileErrorsWatched)
    }

internal fun declaredJson(
    declared: List<DeclaredVariable>,
    variables: Map<String, String>,
    sensitive: Set<String>,
): JsonArray =
    JsonArray(
        declared.map { variable ->
            val value = variables[variable.name]?.takeIf { it.isNotEmpty() }
            buildJsonObject {
                put("name", variable.name)
                put("description", variable.description)
                put("type", variable.type)
                put("required", variable.required)
                put("secret", variable.secret)
                variable.default?.takeUnless { variable.secret }?.let { put("default", maskedSetting(variable.name, it, sensitive).value) }
                variable.example?.takeUnless { variable.secret }?.let { put("example", maskedSetting(variable.name, it, sensitive).value) }
                put("set", value != null)
                if (value != null) {
                    val shown =
                        if (variable.secret) {
                            EnvironmentRow(
                                variable.name,
                                "***",
                                true,
                            )
                        } else {
                            maskedSetting(variable.name, value, sensitive)
                        }
                    put("value", shown.value)
                    if (shown.hidden) put("hidden", true)
                }
            }
        },
    )
