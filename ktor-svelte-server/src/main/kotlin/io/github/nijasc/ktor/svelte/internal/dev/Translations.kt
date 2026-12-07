package io.github.nijasc.ktor.svelte.internal.dev

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

private val SOURCE_EXTENSIONS = setOf("svelte", "ts", "js", "mts", "mjs")
private val MEMBER_NAME = Regex("""\.\s*([A-Za-z_]\w*)""")
private val QUOTED_KEY = Regex("""['"`]([A-Za-z][A-Za-z0-9_-]*)['"`]""")
private val MESSAGE_CALL = Regex("""\b(?:m|messages)\s*\.\s*([A-Za-z_]\w*)""")
private const val MAX_USAGES = 20

internal class TranslationProblem(
    message: String,
    val conflict: Boolean = false,
) : Exception(message)

internal class MessageChange(
    val key: String,
    val locale: String,
    val value: String,
)

internal class Extraction(
    val file: String,
    val start: Int,
    val end: Int,
    val original: String,
    val key: String,
)

private class SourceText(
    val file: File,
    val relative: String,
    val text: String,
)

internal class TranslationWorkspace(
    private val projectDir: File,
    private val frontendDir: File?,
    private val messagesDir: File?,
    private val kotlinDir: File?,
    val locales: List<String>,
    defaultLocale: String?,
) {
    val defaultLocale: String? = defaultLocale ?: locales.firstOrNull()
    private val sourceDir: File? get() = frontendDir?.resolve("src")

    private fun relative(file: File): String = file.absoluteFile.relativeToOrSelf(projectDir.absoluteFile).invariantSeparatorsPath

    private fun ready(): Boolean = locales.isNotEmpty() && messagesDir != null

    private fun requireReady() {
        if (locales.isEmpty()) throw TranslationProblem("i18n is off. Add svelte { libraries { i18n { } } } to the build.")
        if (messagesDir ==
            null
        ) {
            throw TranslationProblem("The app does not know where the frontend is. Run it through ./gradlew svelteDevAll.")
        }
    }

    private fun localeFiles(): List<LocaleFile> {
        val directory = messagesDir ?: return emptyList()
        return locales.map { readLocaleFile(it, directory.resolve("$it.json")) }
    }

    private fun excludedFolders(): Set<File> {
        val src = sourceDir ?: return emptySet()
        return setOf(src.resolve("lib/ktor-svelte"), src.resolve("lib/api")).map { it.absoluteFile }.toSet()
    }

    private fun sources(): List<SourceText> {
        val excluded = excludedFolders()
        val frontend =
            sourceDir
                ?.takeIf { it.isDirectory }
                ?.walkTopDown()
                ?.onEnter { it.absoluteFile !in excluded && it.name != "node_modules" }
                ?.filter { it.isFile && it.extension in SOURCE_EXTENSIONS }
                .orEmpty()
        val kotlin =
            kotlinDir
                ?.takeIf { it.isDirectory }
                ?.walkTopDown()
                ?.filter { it.isFile && it.extension == "kt" }
                .orEmpty()
        return (frontend + kotlin)
            .map { SourceText(it.absoluteFile, relative(it), it.readText()) }
            .sortedBy { it.relative }
            .toList()
    }

    private fun svelteFiles(): List<File> {
        val excluded = excludedFolders()
        return sourceDir
            ?.takeIf { it.isDirectory }
            ?.walkTopDown()
            ?.onEnter { it.absoluteFile !in excluded && it.name != "node_modules" }
            ?.filter { it.isFile && it.extension == "svelte" }
            ?.sortedBy { it.invariantSeparatorsPath }
            ?.toList()
            .orEmpty()
    }

    private fun lineOf(
        text: String,
        offset: Int,
    ): Int = 1 + (0 until offset).count { text[it] == '\n' }

    @Synchronized
    fun report(allow: (String) -> Unit): JsonObject =
        buildJsonObject {
            put("enabled", locales.isNotEmpty())
            put("ready", ready())
            putJsonArray("locales") { locales.forEach { add(JsonPrimitive(it)) } }
            put("default", defaultLocale)
            put("directory", messagesDir?.let(::relative))
            put("frontend", frontendDir?.let(::relative))
            if (!ready()) return@buildJsonObject
            val files = localeFiles()
            putJsonArray("files") {
                files.forEach { file ->
                    addJsonObject {
                        put("locale", file.locale)
                        put("file", relative(file.file))
                        put("exists", file.exists)
                        put("problem", file.problem)
                    }
                }
            }
            val reference = files.firstOrNull { it.locale == defaultLocale }?.messages.orEmpty()
            val keys = LinkedHashSet<String>(reference.keys).apply { files.forEach { addAll(it.messages.keys) } }
            val sources = sources()
            val members = HashSet<String>()
            val quoted = HashSet<String>()
            val functions = keys.groupBy(::messageFunctionName)
            val usages = HashMap<String, MutableList<Pair<SourceText, Int>>>()
            sources.forEach { source ->
                MEMBER_NAME.findAll(source.text).mapTo(members) { it.groupValues[1] }
                QUOTED_KEY.findAll(source.text).mapTo(quoted) { it.groupValues[1] }
                MESSAGE_CALL.findAll(source.text).forEach { match ->
                    functions[match.groupValues[1]]?.forEach { key ->
                        usages.getOrPut(key) { mutableListOf() } +=
                            source to match.range.first
                    }
                }
                QUOTED_KEY.findAll(source.text).forEach { match ->
                    val key = match.groupValues[1]
                    if (key in keys && '-' in key) usages.getOrPut(key) { mutableListOf() } += source to match.range.first
                }
            }
            putJsonArray("messages") {
                keys.forEach { key ->
                    addJsonObject {
                        put("key", key)
                        put("function", messageFunctionName(key))
                        put("valid", isMessageKey(key))
                        putJsonObject("values") { files.forEach { file -> put(file.locale, file.messages[key]) } }
                        putJsonObject("params") {
                            files.forEach { file ->
                                file.messages[key]?.let { text ->
                                    putJsonArray(file.locale) { messageShape(text).names.forEach { add(JsonPrimitive(it)) } }
                                }
                            }
                        }
                        putJsonObject("problems") {
                            files.forEach { file ->
                                file.messages[key]?.let { text -> messageShape(text).problems.firstOrNull()?.let { put(file.locale, it) } }
                            }
                        }
                        put("used", messageFunctionName(key) in members || key in quoted)
                        val found = usages[key].orEmpty().distinctBy { (source, offset) -> source.relative to lineOf(source.text, offset) }
                        put("usageCount", found.size)
                        putJsonArray("usages") {
                            found.take(MAX_USAGES).forEach { (source, offset) ->
                                addJsonObject {
                                    put("file", source.relative)
                                    put("line", lineOf(source.text, offset))
                                    put("path", source.file.invariantSeparatorsPath.also(allow))
                                }
                            }
                        }
                    }
                }
            }
        }

    @Synchronized
    fun scan(allow: (String) -> Unit): JsonObject {
        requireReady()
        val src = sourceDir ?: throw TranslationProblem("The app does not know where the frontend is.")
        val reference = localeFiles().firstOrNull { it.locale == defaultLocale }?.messages.orEmpty()
        val byText = reference.entries.groupBy({ it.value }, { it.key })
        val functions = reference.keys.map(::messageFunctionName).toMutableSet()
        val suggested = HashMap<String, String>()
        val files = svelteFiles()
        return buildJsonObject {
            put("files", files.size)
            putJsonArray("candidates") {
                files.forEach { file ->
                    val text = file.readText()
                    val pathInSrc = file.absoluteFile.relativeTo(src.absoluteFile).invariantSeparatorsPath
                    val context = keyContext(pathInSrc)
                    scanSvelteTexts(text).forEach { candidate ->
                        val existing = byText[candidate.message]?.firstOrNull()
                        val key =
                            existing ?: suggested.getOrPut(candidate.message) {
                                suggestKey(context, candidate.message) { key -> key in reference || messageFunctionName(key) in functions }
                                    .also { functions += messageFunctionName(it) }
                            }
                        addJsonObject {
                            put("file", relative(file))
                            put("path", file.absoluteFile.invariantSeparatorsPath.also(allow))
                            put("line", candidate.line)
                            put("start", candidate.start)
                            put("end", candidate.end)
                            put("original", candidate.original)
                            put("message", candidate.message)
                            put("attribute", candidate.attribute)
                            put("script", candidate.inScript)
                            put("key", key)
                            put("existing", existing != null)
                            put("replacement", candidate.replacement(messageFunctionName(key)))
                            putJsonArray("params") { candidate.parameters.forEach { add(JsonPrimitive(it.name)) } }
                        }
                    }
                }
            }
        }
    }

    private fun checkKey(key: String) {
        if (!isMessageKey(key)) throw TranslationProblem("'$key' is not a valid key. Start with a letter and use letters, digits, - and _.")
    }

    private fun write(
        files: List<LocaleFile>,
        update: (String, LinkedHashMap<String, String>) -> LinkedHashMap<String, String>,
    ) {
        files.forEach { file -> writeLocaleFile(file.file, update(file.locale, file.messages)) }
    }

    @Synchronized
    fun save(changes: List<MessageChange>): Int {
        requireReady()
        changes.forEach { change ->
            checkKey(change.key)
            if (change.locale !in
                locales
            ) {
                throw TranslationProblem("'${change.locale}' is not one of the locales ${locales.joinToString()}.")
            }
        }
        val byLocale = changes.groupBy { it.locale }
        write(localeFiles().filter { it.locale in byLocale }) { locale, messages ->
            byLocale.getValue(locale).fold(messages) { current, change -> insertMessage(current, change.key, change.value) }
        }
        return changes.size
    }

    @Synchronized
    fun add(
        key: String,
        values: Map<String, String>,
    ) {
        requireReady()
        checkKey(key)
        val files = localeFiles()
        if (files.any { key in it.messages }) throw TranslationProblem("'$key' already exists.", conflict = true)
        val clash = files.flatMap { it.messages.keys }.firstOrNull { messageFunctionName(it) == messageFunctionName(key) }
        if (clash != null) throw TranslationProblem("'$key' would generate the same function as '$clash'.", conflict = true)
        val fallback = values[defaultLocale]?.takeIf { it.isNotBlank() } ?: throw TranslationProblem("Write the $defaultLocale text first.")
        write(files) { locale, messages -> insertMessage(messages, key, values[locale]?.takeIf { it.isNotBlank() } ?: fallback) }
    }

    @Synchronized
    fun delete(keys: Collection<String>): Int {
        requireReady()
        val gone = keys.toSet()
        val files = localeFiles()
        val removed =
            files
                .flatMap { it.messages.keys }
                .toSet()
                .intersect(gone)
                .size
        write(files) { _, messages -> LinkedHashMap(messages.filterKeys { it !in gone }) }
        return removed
    }

    private fun rewriteCalls(replacements: Map<String, String>): List<String> {
        if (replacements.isEmpty()) return emptyList()
        val pattern = Regex("""\b(m|messages)(\s*\.\s*)(${replacements.keys.joinToString("|") { Regex.escape(it) }})\b""")
        return sources().mapNotNull { source ->
            val updated =
                pattern.replace(source.text) { match ->
                    match.groupValues[1] + match.groupValues[2] +
                        replacements.getValue(match.groupValues[3])
                }
            if (updated == source.text) {
                null
            } else {
                source.file.writeText(updated)
                source.relative
            }
        }
    }

    @Synchronized
    fun rename(
        from: String,
        to: String,
    ): List<String> {
        requireReady()
        checkKey(to)
        val files = localeFiles()
        if (files.none { from in it.messages }) throw TranslationProblem("'$from' does not exist.", conflict = true)
        if (files.any { to in it.messages }) throw TranslationProblem("'$to' already exists.", conflict = true)
        val clash = files.flatMap { it.messages.keys }.firstOrNull { it != from && messageFunctionName(it) == messageFunctionName(to) }
        if (clash != null) throw TranslationProblem("'$to' would generate the same function as '$clash'.", conflict = true)
        write(files) { _, messages ->
            val renamed = linkedMapOf<String, String>()
            messages.forEach { (key, value) -> renamed[if (key == from) to else key] = value }
            renamed
        }
        return rewriteCalls(mapOf(messageFunctionName(from) to messageFunctionName(to)))
    }

    @Synchronized
    fun merge(
        into: String,
        keys: Collection<String>,
    ): List<String> {
        requireReady()
        val files = localeFiles()
        if (files.none { into in it.messages }) throw TranslationProblem("'$into' does not exist.", conflict = true)
        val others = keys.filter { it != into }.toSet()
        val changed = rewriteCalls(others.associate { messageFunctionName(it) to messageFunctionName(into) })
        write(localeFiles()) { _, messages -> LinkedHashMap(messages.filterKeys { it !in others }) }
        return changed
    }

    private fun svelteFile(path: String): File {
        val src = sourceDir?.canonicalFile ?: throw TranslationProblem("The app does not know where the frontend is.")
        val file = projectDir.resolve(path).canonicalFile
        val inside = file.toPath().startsWith(src.toPath())
        val generated = excludedFolders().any { file.toPath().startsWith(it.canonicalFile.toPath()) }
        if (!inside || generated || file.extension != "svelte" || !file.isFile) {
            throw TranslationProblem("Only .svelte files of your own frontend sources can be changed: $path")
        }
        return file
    }

    @Synchronized
    fun extract(items: List<Extraction>): List<String> {
        requireReady()
        if (items.isEmpty()) return emptyList()
        val files = items.groupBy { it.file }.mapKeys { (path, _) -> svelteFile(path) }
        val texts = files.keys.associateWith { it.readText() }
        val candidates = texts.mapValues { (_, text) -> scanSvelteTexts(text).associateBy { it.start to it.end } }
        val catalog = localeFiles()
        val reference = catalog.firstOrNull { it.locale == defaultLocale }?.messages.orEmpty()
        val wanted = linkedMapOf<String, String>()
        val planned =
            files.map { (file, extractions) ->
                val found = candidates.getValue(file)
                file to
                    extractions.map { item ->
                        checkKey(item.key)
                        val candidate = found[item.start to item.end]?.takeIf { it.original == item.original }
                        candidate ?: throw TranslationProblem("${relative(file)} changed since the scan. Scan again.", conflict = true)
                        val known = reference[item.key] ?: wanted[item.key]
                        if (known != null && known != candidate.message) {
                            throw TranslationProblem(
                                "'${item.key}' already holds \"$known\", not \"${candidate.message}\".",
                                conflict = true,
                            )
                        }
                        val clash =
                            (reference.keys + wanted.keys).firstOrNull {
                                it != item.key &&
                                    messageFunctionName(it) == messageFunctionName(item.key)
                            }
                        if (clash !=
                            null
                        ) {
                            throw TranslationProblem("'${item.key}' would generate the same function as '$clash'.", conflict = true)
                        }
                        if (item.key !in reference) wanted[item.key] = candidate.message
                        candidate to item.key
                    }
            }
        if (wanted.isNotEmpty()) {
            write(catalog) { _, messages ->
                wanted.entries.fold(messages) { current, (key, message) ->
                    if (key in
                        current
                    ) {
                        current
                    } else {
                        insertMessage(current, key, message)
                    }
                }
            }
        }
        return planned.map { (file, replacements) ->
            var text = texts.getValue(file)
            replacements.sortedByDescending { it.first.start }.forEach { (candidate, key) ->
                text = text.substring(0, candidate.start) + candidate.replacement(messageFunctionName(key)) + text.substring(candidate.end)
            }
            file.writeText(withMessagesImport(text))
            relative(file)
        }
    }
}
