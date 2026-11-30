package io.github.nijasc.ktor.svelte.gradle.tasks

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class IdeaModuleTest {
    private val moduleFile = ".idea/modules/frontend.iml"
    private val entry = "<module fileurl=\"file://\$PROJECT_DIR\$/$moduleFile\" filepath=\"\$PROJECT_DIR\$/$moduleFile\" />"

    @Test
    fun `a project without modules xml gets one that lists only the frontend`() {
        val xml = modulesXmlWith(null, moduleFile)
        assertContains(xml, "<component name=\"ProjectModuleManager\">")
        assertContains(xml, "      $entry\n    </modules>")
    }

    @Test
    fun `existing modules stay and the frontend is added once`() {
        val current =
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project version=\"4\">\n  <component name=\"ProjectModuleManager\">\n" +
                "    <modules>\n      <module fileurl=\"file://\$PROJECT_DIR\$/tools.iml\" filepath=\"\$PROJECT_DIR\$/tools.iml\" />\n" +
                "    </modules>\n  </component>\n</project>\n"
        val updated = modulesXmlWith(current, moduleFile)
        assertContains(updated, "tools.iml")
        assertContains(updated, "      $entry\n    </modules>")
        assertEquals(updated, modulesXmlWith(updated, moduleFile))
    }

    @Test
    fun `an empty module list is filled`() {
        val current = "<project version=\"4\">\n  <component name=\"ProjectModuleManager\">\n    <modules />\n  </component>\n</project>\n"
        val updated = modulesXmlWith(current, moduleFile)
        assertFalse("<modules />" in updated)
        assertContains(updated, "    <modules>\n      $entry\n    </modules>\n  </component>")
    }

    @Test
    fun `the web module marks sources and leaves build output out`() {
        val xml = frontendModuleXml("file://\$MODULE_DIR\$/../../frontend", "build")
        assertContains(xml, "type=\"WEB_MODULE\"")
        assertContains(xml, "<sourceFolder url=\"file://\$MODULE_DIR\$/../../frontend/src\" isTestSource=\"false\" />")
        assertContains(xml, "<excludeFolder url=\"file://\$MODULE_DIR\$/../../frontend/build\" />")
        assertContains(xml, "<excludeFolder url=\"file://\$MODULE_DIR\$/../../frontend/.svelte-kit\" />")
    }
}
