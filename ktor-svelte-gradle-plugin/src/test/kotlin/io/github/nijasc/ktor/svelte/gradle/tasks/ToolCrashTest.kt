package io.github.nijasc.ktor.svelte.gradle.tasks

import io.github.nijasc.ktor.svelte.gradle.runsOnlyDevTasks
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolCrashTest {
    private val bunCrash =
        """
        Bun v1.3.14 (0d9b296a) Windows x64
        Args: "node" "C:\app\frontend\node_modules\vite\bin\vite.js" "build"
        panic(thread 43340): Segmentation fault at address 0x1D29CDFC658
        oh no: Bun has crashed. This indicates a bug in Bun, not your code.
         https://bun.report/1.3.14/wn10d9b296gzFugggCiv4niC4y/pwBk83
        error: script "build" exited with code 3
        """.trimIndent()

    @Test
    fun `a Bun crash names the version, blames Bun and links the crash report`() {
        val hint = assertNotNull(crashHint(bunCrash, 3))
        assertContains(hint, "Bun 1.3.14 crashed")
        assertContains(hint, "not in your code")
        assertContains(hint, "svelte { bunVersion")
        assertContains(hint, "https://bun.report/1.3.14/wn10d9b296gzFugggCiv4niC4y/pwBk83")
    }

    @Test
    fun `a segfault of another tool or a Windows access violation gets a generic hint`() {
        assertContains(assertNotNull(crashHint("Segmentation fault (core dumped)", 139)), "frontend tool crashed")
        assertContains(assertNotNull(crashHint("", -1073741819)), "frontend tool crashed")
    }

    @Test
    fun `an ordinary failure gets no crash hint`() {
        assertNull(crashHint("error: src/routes/+page.svelte:3:5 Unexpected token", 1))
    }

    @Test
    fun `recent output keeps only the last lines`() {
        val output = RecentOutput(limit = 2)
        listOf("one", "two", "three").forEach(output::add)
        output.finish()
        assertEquals("two\nthree", output.text(0))
    }

    @Test
    fun `only a run of svelteDevAll alone skips the production frontend build`() {
        assertTrue(runsOnlyDevTasks(listOf(":bootstrap:svelteDevAll")))
        assertTrue(runsOnlyDevTasks(listOf("dev", "--full-stack-traces")))
        assertFalse(runsOnlyDevTasks(listOf("svelteDevAll", "jar")))
        assertFalse(runsOnlyDevTasks(listOf("build")))
        assertFalse(runsOnlyDevTasks(emptyList()))
    }
}
