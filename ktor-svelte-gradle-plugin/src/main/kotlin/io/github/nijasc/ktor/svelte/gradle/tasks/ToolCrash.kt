package io.github.nijasc.ktor.svelte.gradle.tasks

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val WINDOWS_ACCESS_VIOLATION = -1073741819
private val BUN_REPORT = Regex("""https://bun\.report/\S+""")
private val BUN_VERSION = Regex("""Bun v(\d+\.\d+\.\d+\S*)""")

internal fun crashHint(
    output: String,
    exitCode: Int,
): String? {
    val bunCrashed = "Bun has crashed" in output
    val segfault = bunCrashed || "Segmentation fault" in output || exitCode == WINDOWS_ACCESS_VIOLATION
    if (!segfault) return null
    if (!bunCrashed) {
        return "The frontend tool crashed with a segmentation fault. This is a bug in the tool, not in your code. " +
            "Running the task again usually works. If it keeps crashing, update the tool or set svelte { packageManager = ... } to another one."
    }
    val version =
        BUN_VERSION
            .find(output)
            ?.groupValues
            ?.get(1)
            ?.let { "Bun $it" } ?: "Bun"
    val report =
        BUN_REPORT
            .find(output)
            ?.value
            ?.let { " Report it to the Bun team with $it" }
            .orEmpty()
    return "$version crashed with a segmentation fault. This is a bug in Bun, not in your code or in ktor-svelte. " +
        "Running the task again usually works. If it keeps crashing, pin another Bun with svelte { bunVersion = \"...\" }, " +
        "or set svelte { packageManager = ... } to another tool." + report
}

internal class RecentOutput(
    private val limit: Int = 200,
) {
    private val lines = ArrayDeque<String>()
    private val finished = CountDownLatch(1)

    @Synchronized
    fun add(line: String) {
        lines.addLast(line)
        if (lines.size > limit) lines.removeFirst()
    }

    fun finish() {
        finished.countDown()
    }

    fun text(waitMillis: Long): String {
        finished.await(waitMillis, TimeUnit.MILLISECONDS)
        return synchronized(this) { lines.joinToString("\n") }
    }
}
