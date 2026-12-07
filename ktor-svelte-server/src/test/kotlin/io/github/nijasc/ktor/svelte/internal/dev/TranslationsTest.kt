package io.github.nijasc.ktor.svelte.internal.dev

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslationsTest {
    private class Project(
        val root: File,
    ) {
        val frontend = root.resolve("frontend")
        val messages = frontend.resolve("messages")
        val workspace = TranslationWorkspace(root, frontend, messages, root.resolve("src/main/kotlin"), listOf("en", "de"), "en")

        fun file(
            path: String,
            text: String,
        ) = root.resolve(path).apply {
            parentFile.mkdirs()
            writeText(text)
        }

        fun read(path: String) = root.resolve(path).readText()
    }

    private fun project(block: Project.() -> Unit) {
        val root = Files.createTempDirectory("translations").toFile()
        try {
            Project(root).block()
        } finally {
            root.deleteRecursively()
        }
    }

    private fun JsonObject.message(key: String) =
        getValue("messages").jsonArray.map { it.jsonObject }.single {
            it.getValue("key").jsonPrimitive.content ==
                key
        }

    @Test
    fun `reports values, parameters, problems and where each message is used`() =
        project {
            file("frontend/messages/en.json", """{ "app-title": "Notes", "greeting": "Hi {name}", "old-banner": "Old" }""")
            file("frontend/messages/de.json", """{ "app-title": "Notizen", "greeting": "Hallo {nme", "only-de": "Nur" }""")
            file("frontend/src/routes/+page.svelte", "<h1>{m.appTitle()}</h1>\n<p>{m.greeting({ name })}</p>")
            file("src/main/kotlin/App.kt", "fun hi() = call.messages.greeting(\"Ada\")")
            val allowed = mutableListOf<String>()

            val report = workspace.report { allowed += it }

            assertTrue(report.getValue("ready").jsonPrimitive.boolean)
            val greeting = report.message("greeting")
            assertEquals(
                listOf("name"),
                greeting
                    .getValue("params")
                    .jsonObject
                    .getValue("en")
                    .jsonArray
                    .map { it.jsonPrimitive.content },
            )
            assertContains(
                greeting
                    .getValue("problems")
                    .jsonObject
                    .getValue("de")
                    .jsonPrimitive.content,
                "never closed",
            )
            assertEquals(2, greeting.getValue("usageCount").jsonPrimitive.int)
            assertEquals(
                listOf("frontend/src/routes/+page.svelte", "src/main/kotlin/App.kt"),
                greeting.getValue("usages").jsonArray.map {
                    it.jsonObject
                        .getValue("file")
                        .jsonPrimitive.content
                },
            )
            assertFalse(
                report
                    .message("old-banner")
                    .getValue("used")
                    .jsonPrimitive.boolean,
            )
            assertEquals(
                "null",
                report
                    .message("only-de")
                    .getValue("values")
                    .jsonObject
                    .getValue("en")
                    .toString(),
            )
            assertTrue(allowed.isNotEmpty())
        }

    @Test
    fun `saves translations in the file's own order and indentation`() =
        project {
            file("frontend/messages/en.json", "{\n    \"a\": \"A\",\n    \"c\": \"C\"\n}\n")
            file("frontend/messages/de.json", "{\n    \"c\": \"C\",\n    \"a\": \"A\"\n}\n")

            workspace.save(listOf(MessageChange("b", "en", "B \"quoted\""), MessageChange("b", "de", "Bé"), MessageChange("c", "de", "Ce")))

            assertEquals("{\n    \"a\": \"A\",\n    \"b\": \"B \\\"quoted\\\"\",\n    \"c\": \"C\"\n}\n", read("frontend/messages/en.json"))
            assertEquals("{\n    \"c\": \"Ce\",\n    \"a\": \"A\",\n    \"b\": \"Bé\"\n}\n", read("frontend/messages/de.json"))
        }

    @Test
    fun `adds a message to every locale and refuses clashing names`() =
        project {
            file("frontend/messages/en.json", """{ "save-button": "Save" }""")
            file("frontend/messages/de.json", """{ "save-button": "Speichern" }""")

            workspace.add("cancel", mapOf("en" to "Cancel"))

            assertContains(read("frontend/messages/de.json"), "\"cancel\": \"Cancel\"")
            assertFailsWith<TranslationProblem> { workspace.add("save_button", mapOf("en" to "Save")) }
            assertFailsWith<TranslationProblem> { workspace.add("9lives", mapOf("en" to "x")) }
        }

    @Test
    fun `renames a message in the files and in the code that calls it`() =
        project {
            file("frontend/messages/en.json", """{ "old-name": "Hello", "other": "x" }""")
            file("frontend/messages/de.json", """{ "old-name": "Hallo", "other": "x" }""")
            file("frontend/src/routes/+page.svelte", "<p>{m.oldName()}</p><p>{m.oldNameLonger()}</p>")
            file("src/main/kotlin/App.kt", "val text = call.messages.oldName()")

            val changed = workspace.rename("old-name", "new-name")

            assertEquals(listOf("frontend/src/routes/+page.svelte", "src/main/kotlin/App.kt"), changed)
            assertEquals("<p>{m.newName()}</p><p>{m.oldNameLonger()}</p>", read("frontend/src/routes/+page.svelte"))
            assertEquals("val text = call.messages.newName()", read("src/main/kotlin/App.kt"))
            assertContains(read("frontend/messages/de.json"), "\"new-name\": \"Hallo\"")
        }

    @Test
    fun `merges duplicates into one message and deletes the rest`() =
        project {
            file("frontend/messages/en.json", """{ "save": "Save", "form-save": "Save", "other": "x" }""")
            file("frontend/messages/de.json", """{ "save": "Speichern", "form-save": "Sichern", "other": "x" }""")
            file("frontend/src/lib/Form.svelte", "<button>{m.formSave()}</button>")

            workspace.merge("save", listOf("save", "form-save"))

            assertEquals("<button>{m.save()}</button>", read("frontend/src/lib/Form.svelte"))
            assertEquals("{\n  \"save\": \"Speichern\",\n  \"other\": \"x\"\n}\n", read("frontend/messages/de.json"))
            assertEquals(1, workspace.delete(listOf("other", "missing")))
            assertEquals("{\n  \"save\": \"Save\"\n}\n", read("frontend/messages/en.json"))
        }

    @Test
    fun `extracts texts into messages, reusing existing ones, and rewrites the component`() =
        project {
            file("frontend/messages/en.json", """{ "save": "Save" }""")
            file("frontend/messages/de.json", """{ "save": "Speichern" }""")
            file("frontend/src/lib/ktor-svelte/Generated.svelte", "<p>Never touched</p>")
            val page =
                file(
                    "frontend/src/routes/board/+page.svelte",
                    "<script lang=\"ts\">\n    let { name } = ${"$"}props();\n    const intro = 'Plan your week';\n</script>\n\n<h1>Welcome {name}</h1>\n<button title=\"Save\">Save</button>\n",
                )

            val scan = workspace.scan {}
            val candidates = scan.getValue("candidates").jsonArray.map { it.jsonObject }

            assertEquals(
                listOf("Plan your week", "Welcome {name}", "Save", "Save"),
                candidates.map { it.getValue("message").jsonPrimitive.content },
            )
            assertEquals(
                listOf("board-plan-your-week", "board-welcome", "save", "save"),
                candidates.map { it.getValue("key").jsonPrimitive.content },
            )
            assertTrue(
                candidates
                    .last()
                    .getValue("existing")
                    .jsonPrimitive.boolean,
            )

            workspace.extract(
                candidates.map {
                    Extraction(
                        it.getValue("file").jsonPrimitive.content,
                        it.getValue("start").jsonPrimitive.int,
                        it.getValue("end").jsonPrimitive.int,
                        it.getValue("original").jsonPrimitive.content,
                        it.getValue("key").jsonPrimitive.content,
                    )
                },
            )

            assertEquals(
                "<script lang=\"ts\">\n    import { m } from '#i18n';\n    let { name } = ${"$"}props();\n    const intro = m.boardPlanYourWeek();\n</script>\n\n<h1>{m.boardWelcome({ name })}</h1>\n<button title={m.save()}>{m.save()}</button>\n",
                page.readText(),
            )
            assertContains(read("frontend/messages/en.json"), "\"board-welcome\": \"Welcome {name}\"")
            assertContains(read("frontend/messages/de.json"), "\"board-welcome\": \"Welcome {name}\"")
            assertEquals("<p>Never touched</p>", read("frontend/src/lib/ktor-svelte/Generated.svelte"))
        }

    @Test
    fun `refuses stale extractions and files outside the frontend sources`() =
        project {
            file("frontend/messages/en.json", "{}")
            file("frontend/messages/de.json", "{}")
            file("frontend/src/routes/+page.svelte", "<h1>Hello</h1>")
            file("secret.svelte", "<h1>Hello</h1>")

            val stale =
                assertFailsWith<TranslationProblem> {
                    workspace.extract(listOf(Extraction("frontend/src/routes/+page.svelte", 4, 9, "Hallo", "home-hello")))
                }
            assertTrue(stale.conflict)
            assertFailsWith<TranslationProblem> { workspace.extract(listOf(Extraction("secret.svelte", 4, 9, "Hello", "x"))) }
            assertFailsWith<TranslationProblem> {
                workspace.extract(
                    listOf(Extraction("frontend/src/../../secret.svelte", 4, 9, "Hello", "x")),
                )
            }
            assertEquals("<h1>Hello</h1>", read("frontend/src/routes/+page.svelte"))
        }
}
