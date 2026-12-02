package io.github.nijasc.ktor.svelte.internal.typescript

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class FieldActionBehaviourTest {
    @TempDir
    lateinit var dir: File

    private fun bun(): File? {
        val names = if (System.getProperty("os.name").startsWith("Windows")) listOf("bun.exe", "bun.cmd") else listOf("bun")
        return System
            .getenv("PATH")
            .orEmpty()
            .split(File.pathSeparator)
            .flatMap { folder -> names.map { File(folder, it) } }
            .firstOrNull { it.isFile }
    }

    private fun runHarness(): JsonObject {
        val runtime = bun()
        assumeTrue(runtime != null, "bun is not on PATH, and the field action is TypeScript")
        dir.resolve("form.ts").writeText(typeScriptTemplate("form.ts"))
        val harness = dir.resolve("field-harness.ts")
        harness.writeText(checkNotNull(javaClass.getResource("/field-harness.ts")).readText())
        val process = ProcessBuilder(runtime!!.path, harness.path).directory(dir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(true, process.waitFor(60, TimeUnit.SECONDS), output)
        assertEquals(0, process.exitValue(), output)
        return Json.parseToJsonElement(output.lines().last { it.startsWith("{") }).jsonObject
    }

    private fun JsonObject.writes(step: String) = getValue(step).jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun `updates touch only the attributes that change, so an email input keeps its type and caret`() {
        val result = runHarness()
        assertEquals(
            listOf("set required=", "set maxlength=120", "set type=email", "set autocomplete=email"),
            result.writes("created"),
        )
        assertEquals(listOf("set aria-invalid=true", "set aria-describedby=ktor-svelte-field-1"), result.writes("failing"))
        assertEquals(emptyList(), result.writes("sameError"))
        assertEquals(listOf("remove aria-invalid", "remove aria-describedby"), result.writes("fixed"))
        assertEquals(listOf("remove required", "remove autocomplete", "set maxlength=80"), result.writes("narrowed"))
        assertEquals(
            mapOf("maxlength" to "80", "type" to "email"),
            result.getValue("attributes").jsonObject.mapValues { it.value.jsonPrimitive.content },
        )
    }
}
