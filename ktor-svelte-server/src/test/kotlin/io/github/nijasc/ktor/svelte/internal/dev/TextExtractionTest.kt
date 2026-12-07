package io.github.nijasc.ktor.svelte.internal.dev

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextExtractionTest {
    @Test
    fun `finds text in markup and leaves styles, code and expressions alone`() {
        val source =
            """
            <script lang="ts">
                const href = '/tasks';
            </script>

            <h1>Hello world</h1>
            <p>{m.alreadyDone()}</p>
            <pre>console.log('skip')</pre>
            <span> {count} </span>
            <style>
                p { color: red; }
            </style>
            """.trimIndent()

        val found = scanSvelteTexts(source)

        assertEquals(listOf("Hello world"), found.map { it.message })
        assertEquals(5, found.single().line)
        assertEquals("Hello world", source.substring(found.single().start, found.single().end))
    }

    @Test
    fun `finds texts in script constants, arrays and objects`() {
        val source =
            """
            <script lang="ts">
                import { m } from '#i18n';
                import Card from '#lib/Card.svelte';

                const heading = 'Latest projects';
                const projects = [
                    {
                        name: 'Homelab',
                        description: 'Building and upgrading my own homelab',
                        descriptionLong:
                            'Hotaru is an energy diary app. ' +
                            "I've done it all by myself.",
                        githubUrl: 'https://github.com/x/y',
                        thumbnailUrl: '/projects/homelab/thumbnail.png',
                        imageUrls: ['/projects/a.png', '/projects/b.png'],
                        tags: ['Intel NUC', 'Proxmox']
                    }
                ];
                const steps = ['Plan the work', 'Ship it'];
                const greeting = `Hello ${'$'}{user.name}, welcome back`;
                const notice = 'Saved for ' + user.name;
                const classes = 'flex flex-col gap-4';
                const rows = [{ where: 'Auth.kt, routing = SvelteRouting.Manual' }, { where: 'src/lib/api, use:field' }];
                let mode = ${'$'}state('compact');
                if (mode === 'compact view') console.log('Debug output here');
                const lookup = labels['Some key'];
                const headers = { 'Content-Type': 'application/json' };
            </script>
            """.trimIndent()

        val found = scanSvelteTexts(source)

        assertEquals(
            listOf(
                "Latest projects",
                "Homelab",
                "Building and upgrading my own homelab",
                "Hotaru is an energy diary app. I've done it all by myself.",
                "Plan the work",
                "Ship it",
                "Hello {name}, welcome back",
                "Saved for {name}",
            ),
            found.map { it.message },
        )
        val long = found[3]
        assertTrue(long.original.startsWith("'Hotaru is") && long.original.endsWith("by myself.\""))
        assertEquals("descriptionLong:", source.substring(0, long.start).trimEnd().substringAfterLast(' '))
        assertEquals("m.homeHotaru()", long.replacement("homeHotaru"))
        assertEquals("m.greeting({ name: user.name })", found[6].replacement("greeting"))
        assertEquals("m.saved({ name: user.name })", found[7].replacement("saved"))
    }

    @Test
    fun `skips module scripts and json scripts`() {
        val source =
            """
            <script module>
                export const title = 'Module level text';
            </script>
            <script type="application/ld+json">{ "name": "Some site name" }</script>
            """.trimIndent()

        assertEquals(emptyList(), scanSvelteTexts(source).map { it.message })
    }

    @Test
    fun `turns expressions in a text into parameters`() {
        val found = scanSvelteTexts("<p>Signed in as {user.name}, {items.length} items for {user.name}</p>").single()

        assertEquals("Signed in as {name}, {count} items for {name}", found.message)
        assertEquals("{m.status({ name: user.name, count: items.length })}", found.replacement("status"))
    }

    @Test
    fun `splits texts at blocks and keeps shorthand parameters short`() {
        val found = scanSvelteTexts("{#if open}Welcome {name}{:else}Goodbye{/if}")

        assertEquals(listOf("Welcome {name}", "Goodbye"), found.map { it.message })
        assertEquals("{m.welcome({ name })}", found.first().replacement("welcome"))
    }

    @Test
    fun `finds translatable attributes and replaces the whole attribute`() {
        val source = """<input placeholder="Search tasks" class="input" type="text" /><img alt='Logo of {app}' src="/a.png">"""

        val found = scanSvelteTexts(source)

        assertEquals(listOf("Search tasks", "Logo of {app}"), found.map { it.message })
        assertEquals("placeholder=\"Search tasks\"", found.first().original)
        assertEquals("placeholder={m.searchTasks()}", found.first().replacement("searchTasks"))
        assertEquals("alt={m.logo({ app })}", found.last().replacement("logo"))
    }

    @Test
    fun `collapses whitespace, decodes entities and skips texts without letters`() {
        val found = scanSvelteTexts("<p>\n    Terms &amp;\n    conditions\n</p><span> - </span><b>42</b>")

        assertEquals(listOf("Terms & conditions"), found.map { it.message })
    }

    @Test
    fun `adds the messages import to an existing script`() {
        val source = "<script lang=\"ts\">\n\timport Card from './Card.svelte';\n</script>\n\n<p>{m.hello()}</p>\n"

        assertEquals(
            "<script lang=\"ts\">\n\timport { m } from '#i18n';\n\timport Card from './Card.svelte';\n</script>\n\n<p>{m.hello()}</p>\n",
            withMessagesImport(source),
        )
    }

    @Test
    fun `extends an i18n import that lacks m and leaves a complete one alone`() {
        val partial = "<script lang=\"ts\">\n    import { getLocale } from \"#i18n\";\n</script>\n"
        val complete = "<script lang=\"ts\">\n    import { m, getLocale } from '#i18n';\n</script>\n"

        assertEquals("<script lang=\"ts\">\n    import { m, getLocale } from \"#i18n\";\n</script>\n", withMessagesImport(partial))
        assertEquals(complete, withMessagesImport(complete))
    }

    @Test
    fun `adds a script when there is none and skips the module script`() {
        assertEquals(
            "<script lang=\"ts\">\n    import { m } from '#i18n';\n</script>\n\n<p>{m.hello()}</p>",
            withMessagesImport("<p>{m.hello()}</p>"),
        )
        val withModule = "<script module>\n    export const x = 1;\n</script>\n<p>{m.hello()}</p>"
        assertTrue(
            withMessagesImport(withModule).startsWith("<script lang=\"ts\">\n    import { m } from '#i18n';\n</script>\n\n<script module>"),
        )
    }

    @Test
    fun `suggests keys from the route or component and the text`() {
        assertEquals("board", keyContext("routes/(app)/board/+page.svelte"))
        assertEquals("home", keyContext("routes/+page.svelte"))
        assertEquals("settings-layout", keyContext("routes/settings/+layout.svelte"))
        assertEquals("task-card", keyContext("lib/TaskCard.svelte"))
        assertEquals("board-cafe-creme-for-everyone", suggestKey("board", "Cafe crème for everyone today") { false })
        assertEquals("board-hello-2", suggestKey("board", "Hello {name}") { it == "board-hello" })
    }
}
