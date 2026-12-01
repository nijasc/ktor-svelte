package io.github.nijasc.ktor.svelte.internal.typescript

import io.github.nijasc.ktor.svelte.internal.DeclaredEnvironment
import io.github.nijasc.ktor.svelte.internal.DocLink
import io.github.nijasc.ktor.svelte.internal.ENV_EXAMPLE_FILE
import io.github.nijasc.ktor.svelte.internal.environmentExample
import io.github.nijasc.ktor.svelte.internal.onOwn
import io.ktor.openapi.OpenApiDoc
import io.ktor.openapi.OpenApiInfo
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStarted
import io.ktor.server.application.log
import io.ktor.server.application.pluginOrNull
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.openapi.OpenApiDocSource
import io.ktor.util.AttributeKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val GENERATE_ONLY_PROPERTY = "ktor.svelte.generateTsOnly"
internal const val FRONTEND_DIR_PROPERTY = "ktor.svelte.frontendDir"
private const val VERIFY_REPORT_PROPERTY = "ktor.svelte.generateTsVerify"
private val ROUTE_SOURCES = Path("build/ktor-svelte/routes.json")
private val prettyJson = Json { prettyPrint = true }

internal fun routeSourcesJson(
    operations: List<GeneratedOperation>,
    sources: Map<String, SourceLocation>,
): String =
    prettyJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            operations.sortedBy { it.name }.forEach { operation ->
                putJsonObject(operation.name) {
                    put("method", operation.method)
                    put("path", operation.path)
                    sources["${operation.method} ${operation.path}"]?.let { source ->
                        put("file", source.file)
                        put("line", source.line)
                    }
                }
            }
        },
    ) + "\n"

internal fun isGenerateOnlyRun(): Boolean =
    System.getProperty(VERIFY_REPORT_PROPERTY) != null || System.getProperty(GENERATE_ONLY_PROPERTY) == "true"

internal fun writeIfChanged(
    directory: Path,
    files: Map<String, String>,
): List<String> {
    directory.createDirectories()
    return files.mapNotNull { (name, content) ->
        val file = directory.resolve(name)
        if (file.exists() && file.readText() == content) {
            null
        } else {
            file.writeText(content)
            name
        }
    }
}

internal fun staleFiles(
    directory: Path,
    files: Map<String, String>,
): List<Path> =
    files.mapNotNull { (name, content) ->
        val file = directory.resolve(name)
        file.takeUnless { it.exists() && it.readText().normalizeLineEndings() == content.normalizeLineEndings() }
    }

private fun String.normalizeLineEndings(): String = replace("\r\n", "\n")

internal fun findFrontendRoot(directory: Path): Path? =
    generateSequence(directory.absolute().normalize()) { it.parent }.firstOrNull { it.resolve("package.json").exists() }

internal class TypeScriptRun(
    val output: String,
    val at: Long,
    val succeeded: Boolean,
    val changed: List<String>,
    val problem: String?,
)

private val TypeScriptRunsKey = AttributeKey<ConcurrentHashMap<String, TypeScriptRun>>("KtorSvelteTypeScriptRuns")

internal fun Application.typeScriptRuns(): List<TypeScriptRun> =
    attributes
        .getOrNull(TypeScriptRunsKey)
        ?.values
        ?.sortedBy { it.output }
        .orEmpty()

private fun Application.recordTypeScriptRun(
    output: Path,
    succeeded: Boolean,
    changed: List<String> = emptyList(),
    problem: String? = null,
) {
    val runs = attributes.computeIfAbsent(TypeScriptRunsKey) { ConcurrentHashMap() }
    val name = output.absolute().normalize().toString()
    runs[name] = TypeScriptRun(name, System.currentTimeMillis(), succeeded, changed, problem)
}

internal fun typeScriptOutput(configured: String?): Path =
    Path(configured ?: "${System.getProperty(FRONTEND_DIR_PROPERTY) ?: "frontend"}/src/lib/api")

internal fun readIconNames(apiDirectory: Path): List<String> {
    val file = apiDirectory.resolveSibling("ktor-svelte/icons.json")
    if (!file.exists()) return emptyList()
    return Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonPrimitive.content }
}

internal fun installTypeScriptGeneration(
    application: Application,
    enabled: Boolean,
    configuredOutput: String?,
    apiPrefixes: List<String>,
    excludedPaths: List<String>,
    publicConfigSchema: String?,
    declaredErrors: List<DeclaredError>,
    constants: List<SharedHolder> = emptyList(),
    errorCodes: List<String> = emptyList(),
    cookies: List<CookieSpec> = emptyList(),
    currentUser: CurrentUserType? = null,
    loginPage: String? = null,
    permissions: List<String> = emptyList(),
    guards: List<GuardSpec> = emptyList(),
    errorReportPath: String? = null,
    vitalsCall: String? = null,
    preferences: PreferencesType? = null,
    pageLoads: () -> List<PageLoadSpec> = { emptyList() },
    frontendOutputs: List<Path> = emptyList(),
) {
    val verifyReport = System.getProperty(VERIFY_REPORT_PROPERTY)?.let { Path(it) }
    val generateOnly = verifyReport != null || System.getProperty(GENERATE_ONLY_PROPERTY) == "true"
    if (generateOnly && !enabled) {
        application.onOwn(ApplicationStarted) {
            if (verifyReport != null) {
                application.log.info("ktor-svelte has nothing to verify: generateTs is off.")
                Runtime.getRuntime().halt(0)
            }
            application.log.error("svelteGenerateTs needs install(Svelte) { generateTs = true }." + DocLink.GENERATED_TYPESCRIPT.see())
            Runtime.getRuntime().halt(1)
        }
        return
    }
    if (!enabled || !(application.developmentMode || generateOnly)) return

    val output = typeScriptOutput(configuredOutput)

    fun generatorFor(directory: Path) =
        TypeScriptGenerator(
            apiPrefixes,
            excludedPaths,
            publicConfigSchema,
            readIconNames(directory),
            declaredErrors,
            constants,
            errorCodes,
            cookies,
            currentUser,
            loginPage,
            permissions,
            guards,
            preferences,
            errorReportPath,
            vitalsCall,
        )

    application.onOwn(ApplicationStarted) {
        val succeeded = generate(application, output, generatorFor(output), verifyReport, pageLoads())
        if (verifyReport == null) frontendOutputs.forEach { generate(application, it, generatorFor(it), null) }
        if (generateOnly) Runtime.getRuntime().halt(if (succeeded) 0 else 1)
    }
}

private fun generate(
    application: Application,
    output: Path,
    generator: TypeScriptGenerator,
    verifyReport: Path?,
    pageLoads: List<PageLoadSpec> = emptyList(),
): Boolean {
    if (findFrontendRoot(output) == null) {
        val problem = "no package.json found at or above ${output.absolute()}."
        application.log.warn("ktor-svelte did not generate TypeScript: $problem")
        application.recordTypeScriptRun(output, succeeded = false, problem = problem)
        return false
    }
    return try {
        val openApiJson =
            OpenApiDocSource
                .Routing(schemaInference = BrandedSchemaInference)
                .read(application, OpenApiDoc(info = OpenApiInfo(title = "API", version = "1.0")))
                .content
        val routing = application.pluginOrNull(RoutingRoot)
        val routeFiles = routing?.let { root -> routeSources(root).mapValues { it.value.file } }.orEmpty()
        val files = generator.generate(openApiJson, routeFiles, pageLoads)
        val projectDirectory = Path("").absolute()
        val environmentFile = environmentExample(DeclaredEnvironment.variables())?.let { mapOf(ENV_EXAMPLE_FILE to it) }.orEmpty()
        val routesDirectory = findFrontendRoot(output)!!.resolve("src/routes")
        val pageFiles = pageLoadFiles(routesDirectory, pageLoads.map { it.page })
        if (verifyReport != null) {
            val stale =
                (
                    staleFiles(
                        output,
                        files,
                    ) + staleFiles(projectDirectory, environmentFile) + staleFiles(routesDirectory, pageFiles) +
                        orphanPageLoads(routesDirectory, pageFiles.keys)
                ).map { it.absolute().normalize().toString() }
            verifyReport.parent?.createDirectories()
            verifyReport.writeText(stale.joinToString("") { "$it\n" })
        } else {
            orphanPageLoads(routesDirectory, pageFiles.keys).forEach { it.deleteExisting() }
            val changed =
                writeIfChanged(output, files) + writeIfChanged(projectDirectory, environmentFile) +
                    writeIfChanged(routesDirectory, pageFiles)
            if (changed.isNotEmpty()) application.log.info("ktor-svelte updated ${changed.joinToString()} in $output")
            application.recordTypeScriptRun(output, succeeded = true, changed = changed)
            routing?.let { root ->
                writeIfChanged(
                    ROUTE_SOURCES.parent,
                    mapOf(
                        ROUTE_SOURCES.fileName.toString() to routeSourcesJson(generator.operations, routeSources(root)),
                    ),
                )
            }
        }
        true
    } catch (failure: Exception) {
        application.log.error("ktor-svelte could not generate TypeScript", failure)
        application.recordTypeScriptRun(output, succeeded = false, problem = failure.message ?: failure.javaClass.simpleName)
        false
    }
}

internal fun pageLoadFiles(
    routes: Path,
    pages: List<String>,
): Map<String, String> =
    pages
        .mapNotNull { page ->
            val directory =
                pageDirectory(routes, page)
                    ?: error("pageLoads: no +page.svelte for '$page' under $routes.")
            val file = directory.resolve("+page.ts")
            val handWritten = file.exists() && file.readText().isNotBlank() && !file.readText().startsWith(PAGE_LOAD_PREFIX)
            if (handWritten) null else routes.relativize(file).toString().replace('\\', '/') to pageModuleSource(page)
        }.toMap()

internal fun orphanPageLoads(
    routes: Path,
    generated: Set<String>,
): List<Path> {
    if (!routes.exists()) return emptyList()
    return Files.walk(routes).use { files ->
        files
            .filter { it.fileName.toString() == "+page.ts" }
            .filter { routes.relativize(it).toString().replace('\\', '/') !in generated }
            .filter { it.readText().startsWith(PAGE_LOAD_PREFIX) }
            .toList()
    }
}

private fun pageDirectory(
    routes: Path,
    page: String,
): Path? {
    if (!routes.exists()) return null
    val wanted = page.trim('/').split('/').filter { it.isNotEmpty() }
    return Files.walk(routes).use { files ->
        files
            .filter { it.fileName.toString() == "+page.svelte" }
            .map { it.parent }
            .filter { directory ->
                routes
                    .relativize(directory)
                    .map { it.toString() }
                    .filter { it.isNotEmpty() && !(it.startsWith("(") && it.endsWith(")")) } == wanted
            }.findFirst()
            .orElse(null)
    }
}

internal fun generatedOperations(
    application: Application,
    apiPrefixes: List<String>,
    excludedPaths: List<String>,
): List<GeneratedOperation> {
    val openApiJson =
        OpenApiDocSource
            .Routing(schemaInference = BrandedSchemaInference)
            .read(application, OpenApiDoc(info = OpenApiInfo(title = "API", version = "1.0")))
            .content
    return TypeScriptGenerator(apiPrefixes, excludedPaths).also { it.generate(openApiJson) }.operations.toList()
}
