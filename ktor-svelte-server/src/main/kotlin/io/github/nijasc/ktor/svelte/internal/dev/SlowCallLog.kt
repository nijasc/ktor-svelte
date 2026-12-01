package io.github.nijasc.ktor.svelte.internal.dev

import io.github.nijasc.ktor.svelte.internal.assets.RequestResolver
import io.github.nijasc.ktor.svelte.internal.security.decodedPathOrRaw
import io.github.nijasc.ktor.svelte.internal.subscribeWhileRunning
import io.github.nijasc.ktor.svelte.internal.typescript.SourceLocation
import io.github.nijasc.ktor.svelte.internal.typescript.handlerSource
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.log
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.RoutingRoot
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

private val StartedAt = AttributeKey<Long>("KtorSvelteStartedAt")
private const val KEPT_SLOW_CALLS = 50
private val MatchedRoute = AttributeKey<RoutingNode>("KtorSvelteMatchedRoute")

internal class SlowCallLog(
    private val threshold: Duration,
    private val resolver: RequestResolver,
    private val clock: () -> Long = System::nanoTime,
    private val sensitive: SensitiveFields? = null,
    private val sourceFiles: SourceFiles? = null,
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    private val sources = ConcurrentHashMap<RoutingNode, Any>()
    private val unknown = Any()
    private val kept = ArrayDeque<JsonObject>()

    val thresholdText: String get() = threshold.toString()

    fun recent(): List<JsonObject> = synchronized(kept) { kept.reversed() }

    fun install(application: Application) {
        application.subscribeWhileRunning(RoutingRoot.RoutingCallStarted, { it.application === application }) { call ->
            call.attributes.put(MatchedRoute, call.route)
        }
    }

    fun started(call: ApplicationCall) {
        call.attributes.put(StartedAt, clock())
    }

    fun finished(call: ApplicationCall) {
        val startedAt = call.attributes.getOrNull(StartedAt) ?: return
        if (!resolver.isApiPath(decodedPathOrRaw(call))) return
        val took = (clock() - startedAt).nanoseconds
        if (took < threshold) return
        call.application.log.warn(message(call, took))
        remember(call, took)
    }

    private fun remember(
        call: ApplicationCall,
        took: Duration,
    ) {
        val source = call.attributes.getOrNull(MatchedRoute)?.let(::sourceFor)
        val entry =
            buildJsonObject {
                put("method", call.request.httpMethod.value)
                put("path", sensitive?.maskQuery(call.request.uri) ?: call.request.uri)
                put("ms", took.inWholeMilliseconds)
                put("status", call.response.status()?.value)
                put("at", wallClock())
                if (source != null) {
                    putJsonObject("source") {
                        put("file", source.file)
                        put("line", source.line)
                        sourceFiles?.pathOf(source.file)?.let { put("path", it) }
                    }
                }
            }
        synchronized(kept) {
            kept.addLast(entry)
            if (kept.size > KEPT_SLOW_CALLS) kept.removeFirst()
        }
    }

    fun message(
        call: ApplicationCall,
        took: Duration,
    ): String {
        val source = call.attributes.getOrNull(MatchedRoute)?.let(::sourceFor)
        val where = source?.let { " (${it.file}:${it.line})" }.orEmpty()
        val uri = sensitive?.maskQuery(call.request.uri) ?: call.request.uri
        return "ktor-svelte: slow API call ${call.request.httpMethod.value} $uri took ${took.inWholeMilliseconds} ms$where"
    }

    private fun sourceFor(node: RoutingNode): SourceLocation? = sources.getOrPut(node) { handlerSource(node) ?: unknown } as? SourceLocation
}
