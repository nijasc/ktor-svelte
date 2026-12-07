package io.github.nijasc.ktor.svelte.internal.dev

import io.github.nijasc.ktor.svelte.internal.LibraryConfig
import io.github.nijasc.ktor.svelte.internal.typescript.FRONTEND_DIR_PROPERTY
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

internal const val DEV_TRANSLATIONS_PATH = "/_ktor-svelte/dev/translations"
internal const val MESSAGES_DIR_PROPERTY = "ktor.svelte.messagesDir"

internal fun translationWorkspace(libraries: LibraryConfig): TranslationWorkspace {
    val projectDir = File(System.getProperty("user.dir")).absoluteFile
    val frontendDir = System.getProperty(FRONTEND_DIR_PROPERTY)?.let(::File)
    val messagesDir = System.getProperty(MESSAGES_DIR_PROPERTY)?.let(::File) ?: frontendDir?.resolve("messages")
    return TranslationWorkspace(
        projectDir,
        frontendDir,
        messagesDir,
        projectDir.resolve("src/main/kotlin"),
        libraries.locales,
        libraries.defaultLocale,
    )
}

private fun JsonObject.text(name: String): String =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw TranslationProblem("The request has no '$name'.")

private fun JsonObject.texts(name: String): List<String> =
    this[name]?.jsonArray?.map { it.jsonPrimitive.content } ?: throw TranslationProblem("The request has no '$name'.")

private suspend fun ApplicationCall.respondJson(body: JsonObject) {
    response.header(HttpHeaders.CacheControl, "no-store")
    respondText(body.toString(), ContentType.Application.Json)
}

private fun changedFiles(files: List<String>): JsonObject =
    buildJsonObject {
        putJsonArray("files") { files.forEach { add(JsonPrimitive(it)) } }
    }

internal fun Route.devTranslationRoutes(
    allowRemote: Boolean,
    workspace: TranslationWorkspace,
    sources: SourceFiles,
) {
    suspend fun ApplicationCall.refused(): Boolean {
        if (allowRemote || isLocalCall(this)) return false
        respondText("The ktor-svelte dev client only answers this machine.", status = HttpStatusCode.Forbidden)
        return true
    }

    get(DEV_TRANSLATIONS_PATH) {
        if (call.refused()) return@get
        call.respondJson(workspace.report { sources.allow(it) })
    }
    get("$DEV_TRANSLATIONS_PATH/scan") {
        if (call.refused()) return@get
        try {
            call.respondJson(workspace.scan { sources.allow(it) })
        } catch (problem: TranslationProblem) {
            call.respondText(problem.message.orEmpty(), status = HttpStatusCode.BadRequest)
        }
    }
    val actions: Map<String, (JsonObject) -> JsonObject> =
        mapOf(
            "save" to { body ->
                val changes =
                    body["changes"]?.jsonArray?.map { item ->
                        val change = item.jsonObject
                        MessageChange(change.text("key"), change.text("locale"), change.text("value"))
                    } ?: throw TranslationProblem("The request has no 'changes'.")
                buildJsonObject { put("saved", workspace.save(changes)) }
            },
            "add" to { body ->
                val values = body["values"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
                workspace.add(body.text("key"), values)
                buildJsonObject { put("added", body.text("key")) }
            },
            "delete" to { body -> buildJsonObject { put("deleted", workspace.delete(body.texts("keys"))) } },
            "rename" to { body -> changedFiles(workspace.rename(body.text("from"), body.text("to"))) },
            "merge" to { body -> changedFiles(workspace.merge(body.text("into"), body.texts("keys"))) },
            "extract" to { body ->
                val items =
                    body["items"]?.jsonArray?.map { element ->
                        val item = element.jsonObject
                        Extraction(
                            item.text("file"),
                            item.getValue("start").jsonPrimitive.int,
                            item.getValue("end").jsonPrimitive.int,
                            item.text("original"),
                            item.text("key"),
                        )
                    } ?: throw TranslationProblem("The request has no 'items'.")
                changedFiles(workspace.extract(items))
            },
        )
    actions.forEach { (name, action) ->
        post("$DEV_TRANSLATIONS_PATH/$name") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            when {
                !isLocalCall(call) ->
                    call.respondText(
                        "The ktor-svelte dev dashboard only changes files for this machine.",
                        status = HttpStatusCode.Forbidden,
                    )
                call.request.header(DEV_CLIENT_HEADER) == null ->
                    call.respondText("Only the ktor-svelte dev dashboard changes translations.", status = HttpStatusCode.Forbidden)
                else ->
                    try {
                        val body =
                            runCatching { Json.parseToJsonElement(call.receiveText()).jsonObject }.getOrNull()
                                ?: throw TranslationProblem("The request is not a JSON object.")
                        call.respondJson(action(body))
                    } catch (problem: TranslationProblem) {
                        call.respondText(
                            problem.message.orEmpty(),
                            status = if (problem.conflict) HttpStatusCode.Conflict else HttpStatusCode.BadRequest,
                        )
                    }
            }
        }
    }
}
