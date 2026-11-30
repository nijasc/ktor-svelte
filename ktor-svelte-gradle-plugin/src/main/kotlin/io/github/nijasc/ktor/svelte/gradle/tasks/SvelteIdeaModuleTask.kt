package io.github.nijasc.ktor.svelte.gradle.tasks

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import java.io.File

private const val MODULES_FOLDER = ".idea/modules"

internal fun frontendModuleXml(
    contentUrl: String,
    outputDir: String,
): String {
    val excluded = listOf(outputDir, ".svelte-kit").distinct()
    return buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<module type=\"WEB_MODULE\" version=\"4\">\n")
        append("  <component name=\"NewModuleRootManager\" inherit-compiler-output=\"true\">\n")
        append("    <exclude-output />\n")
        append("    <content url=\"$contentUrl\">\n")
        append("      <sourceFolder url=\"$contentUrl/src\" isTestSource=\"false\" />\n")
        append("      <sourceFolder url=\"$contentUrl/tests\" isTestSource=\"true\" />\n")
        excluded.forEach { append("      <excludeFolder url=\"$contentUrl/$it\" />\n") }
        append("    </content>\n")
        append("    <orderEntry type=\"inheritedJdk\" />\n")
        append("    <orderEntry type=\"sourceFolder\" forTests=\"false\" />\n")
        append("  </component>\n")
        append("</module>\n")
    }
}

internal fun modulesXmlWith(
    current: String?,
    moduleFile: String,
): String {
    val entry = "<module fileurl=\"file://\$PROJECT_DIR\$/$moduleFile\" filepath=\"\$PROJECT_DIR\$/$moduleFile\" />"
    val block = "    <modules>\n      $entry\n    </modules>\n"
    val component = "  <component name=\"ProjectModuleManager\">\n$block  </component>\n"
    return when {
        current == null -> "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project version=\"4\">\n$component</project>\n"
        "\$PROJECT_DIR\$/$moduleFile\"" in current -> current
        "</modules>" in current -> {
            val closing = Regex("( *)</modules>").find(current)!!
            current.replaceRange(closing.range, "${closing.groupValues[1]}  $entry\n${closing.value}")
        }
        "<modules />" in current -> {
            val empty = Regex(" *<modules />\n?").find(current)!!
            current.replaceRange(empty.range, block)
        }
        "</project>" in current -> current.replaceFirst("</project>", "$component</project>")
        else -> current
    }
}

internal const val GRADLE_LINK_XML =
    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<project version=\"4\">\n" +
        "  <component name=\"GradleSettings\">\n" +
        "    <option name=\"linkedExternalProjectsSettings\">\n" +
        "      <GradleProjectSettings>\n" +
        "        <option name=\"externalProjectPath\" value=\"\$PROJECT_DIR\$\" />\n" +
        "      </GradleProjectSettings>\n" +
        "    </option>\n" +
        "  </component>\n" +
        "</project>\n"

@UntrackedTask(because = "Writes IDE files that IntelliJ also changes")
public abstract class SvelteIdeaModuleTask : DefaultTask() {
    @get:Internal
    public abstract val rootDirectory: DirectoryProperty

    @get:Internal
    public abstract val frontendDir: DirectoryProperty

    @get:Input
    public abstract val outputDir: Property<String>

    @TaskAction
    public fun generate() {
        val root = rootDirectory.get().asFile
        val frontend = frontendDir.get().asFile
        val idea = root.resolve(".idea")
        val linkGradle = !idea.exists()
        val name = moduleName(root, frontend)
        val moduleFile = "$MODULES_FOLDER/$name.iml"
        val module = root.resolve(moduleFile)
        val written = mutableListOf<String>()
        if (!module.exists()) {
            module.parentFile.mkdirs()
            val relative = frontend.relativeToOrSelf(module.parentFile).invariantSeparatorsPath
            module.writeText(frontendModuleXml("file://\$MODULE_DIR\$/$relative", outputDir.get()))
            written += moduleFile
        }
        val modules = idea.resolve("modules.xml")
        val current = modules.takeIf(File::isFile)?.readText()
        val updated = modulesXmlWith(current, moduleFile)
        if (updated != current) {
            modules.writeText(updated)
            written += ".idea/modules.xml"
        }
        if (linkGradle) {
            idea.resolve("gradle.xml").writeText(GRADLE_LINK_XML)
            written += ".idea/gradle.xml"
        }
        logger.lifecycle(
            if (written.isEmpty()) {
                "ktor-svelte: IntelliJ already knows $name as a web module."
            } else {
                "ktor-svelte: made $name an IntelliJ web module in ${written.joinToString()}."
            },
        )
    }

    private fun moduleName(
        root: File,
        frontend: File,
    ): String =
        frontend
            .relativeToOrSelf(root)
            .invariantSeparatorsPath
            .replace('/', '-')
            .ifEmpty { frontend.name }
}
