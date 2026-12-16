package io.github.nijasc.ktor.svelte.gradle.libraries

import io.github.nijasc.ktor.svelte.gradle.tasks.updatedPackageJson
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComponentsTest {
    private val daisy = DaisySpec(listOf("light"), "light", null, emptyList())

    private fun spec(
        components: Boolean,
        withDaisy: Boolean = false,
        lucide: Boolean = false,
    ) = LibrarySpec(null, daisy.takeIf { withDaisy }, lucide, null, 5173, "app.generated", components = components)

    @Test
    fun `pagination pages through a Page route and renders items with a snippet`() {
        val plain = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/Pagination.svelte")
        assertContains(plain, "load: (query: Q) => Promise<PageOf<T>>;")
        assertContains(plain, "item: Snippet<[T, number]>;")
        assertContains(plain, "<li>{@render item(entry, index)}</li>")
        assertContains(plain, "export function reload(): Promise<void> {")
        assertContains(plain, "<span class=\"ktor-svelte-paging-page\" aria-live=\"polite\">{pageText(trail.length + 1)}</span>")
        assertContains(plain, ".ktor-svelte-paging-list {")
        assertFalse("{{" in plain)
        val styled = componentFiles(spec(components = true, withDaisy = true)).getValue("$COMPONENTS_DIR/Pagination.svelte")
        assertContains(styled, "<button type=\"button\" class=\"btn btn-sm\" disabled={busy} onclick={loadMore}>{more}</button>")
        assertFalse("<style>" in styled)
        assertFalse("{{" in styled)
    }

    @Test
    fun `the icon input comes only with lucide and keeps the field action and its messages`() {
        assertFalse("$COMPONENTS_DIR/IconInput.svelte" in componentFiles(spec(components = true)))
        val plain = componentFiles(spec(components = true, lucide = true)).getValue("$COMPONENTS_DIR/IconInput.svelte")
        assertContains(plain, "import Icon from '../Icon.svelte';")
        assertContains(plain, "icon: LucideIconName;")
        assertContains(plain, "<div class=\"ktor-svelte-icon-input\" use:keepMessagesBelow>")
        assertContains(plain, "class=\"ktor-svelte-icon-input-control\"")
        assertContains(plain, "use:field={options}")
        assertContains(plain, "box.after(message)")
        assertContains(plain, "aria-pressed={revealed}")
        assertContains(plain, "aria-busy={busy || undefined}")
        assertContains(plain, "<span class=\"ktor-svelte-icon-input-spinner\" aria-hidden=\"true\"></span>")
        assertContains(plain, "<span class=\"ktor-svelte-icon-input-status\" role=\"status\">{busy ? busyLabel : ''}</span>")
        assertContains(plain, "@media (prefers-reduced-motion: reduce)")
        assertContains(plain, ".ktor-svelte-icon-input:focus-within {")
        assertFalse("{{" in plain)
        val styled = componentFiles(spec(components = true, withDaisy = true, lucide = true)).getValue("$COMPONENTS_DIR/IconInput.svelte")
        assertContains(styled, "<div class=\"input w-full\" use:keepMessagesBelow>")
        assertContains(styled, "class=\"ktor-svelte-icon-input-control grow\"")
        assertContains(styled, "class=\"btn btn-ghost btn-xs btn-square -me-1\"")
        assertContains(styled, "<span class=\"loading loading-spinner loading-xs shrink-0 opacity-70\" aria-hidden=\"true\"></span>")
        assertFalse(".ktor-svelte-icon-input {" in styled)
        assertFalse("{{" in styled)
    }

    @Test
    fun `components are generated only when the library is on`() {
        assertFalse(frontendFiles(spec(components = false), null, false).keys.any { it.startsWith(COMPONENTS_DIR) })
        val files = frontendFiles(spec(components = true), null, false)
        assertEquals(
            listOf(
                "DataTable.svelte",
                "DateInput.svelte",
                "DateTimeInput.svelte",
                "EnumSelect.svelte",
                "ErrorPage.svelte",
                "ErrorSummary.svelte",
                "Field.svelte",
                "FileDrop.svelte",
                "FocusHeading.svelte",
                "MaskedInput.svelte",
                "NavigationProgress.svelte",
                "NumberInput.svelte",
                "Pagination.svelte",
                "PasswordStrength.svelte",
                "Sidebar.svelte",
                "ViewTransitions.svelte",
                "masks.ts",
            ),
            files.keys
                .filter { it.startsWith(COMPONENTS_DIR) }
                .map { it.substringAfterLast('/') }
                .sorted(),
        )
        assertTrue(GENERATED_GIT_ATTRIBUTES in files)
        assertFalse(spec(components = true).isEmpty)
    }

    @Test
    fun `the field uses the field action, binds its value and passes the rest to the input`() {
        val field = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/Field.svelte")
        assertContains(field, "import { field, type FieldBounds, type FieldOptions } from '#api';")
        assertContains(field, "value = \$bindable()")
        assertContains(field, "<label class=\"ktor-svelte-field-label\" for={inputId}>\n        {label}\n")
        assertContains(field, "{#if changed}<span class=\"ktor-svelte-field-changed\" role=\"img\"")
        assertContains(field, ".ktor-svelte-field-changed {")
        assertContains(field, "<input id={inputId} class=\"ktor-svelte-field-input\" bind:value use:field={options} {...rest} />")
        assertContains(field, "describedBy: hint ? hintId : undefined")
        assertContains(field, "errorClass: 'field-error'")
        assertContains(field, ".ktor-svelte-field {")
        assertFalse("{{" in field)
    }

    @Test
    fun `with daisyUI the field uses its classes and carries no style of its own`() {
        val field = componentFiles(spec(components = true, withDaisy = true)).getValue("$COMPONENTS_DIR/Field.svelte")
        assertContains(field, "<input id={inputId} class=\"input w-full\" bind:value")
        assertContains(field, "<textarea id={inputId} class=\"textarea w-full\" bind:value")
        assertContains(field, "errorClass: 'text-error text-sm'")
        assertFalse("<style>" in field)
        assertFalse("ktor-svelte-field" in field)
    }

    @Test
    fun `the date and enum inputs are fields with their own control`() {
        val files = componentFiles(spec(components = true, withDaisy = true))
        val field = files.getValue("$COMPONENTS_DIR/Field.svelte")
        assertContains(field, "control?: Snippet<[{ id: string; options: FieldOptions }]>;")
        assertContains(field, "{@render control({ id: inputId, options })}")

        val date = files.getValue("$COMPONENTS_DIR/DateInput.svelte")
        assertContains(date, "<script lang=\"ts\" generics=\"T extends string = string\">")
        assertContains(date, "bind:value={() => value ?? '', (text) => (value = text === '' ? null : (text as T))}")
        assertContains(date, "class=\"input w-full\"")

        val dateTime = files.getValue("$COMPONENTS_DIR/DateTimeInput.svelte")
        assertContains(dateTime, "type=\"datetime-local\"")
        assertContains(dateTime, "date.toISOString() as T")
        assertContains(dateTime, "if (local) return current.slice(0, 16);")

        val select = files.getValue("$COMPONENTS_DIR/EnumSelect.svelte")
        assertContains(select, "options: Readonly<Record<string, T>>;")
        assertContains(select, "<select id={inputId} class=\"select w-full\" bind:value use:field={fieldOptions} {...rest}>")
        assertContains(select, "{#each Object.values(options) as option (option)}")
        files.values.forEach { assertFalse("{{" in it) }
        componentFiles(spec(components = true)).filterKeys { ("Input" in it || "Select" in it) && "NumberInput" !in it }.values.forEach {
            assertContains(it, "class=\"ktor-svelte-field-input\"")
        }
    }

    @Test
    fun `breadcrumbs come with typed routes and name the current page`() {
        assertFalse(
            componentFiles(spec(components = true)).keys.any { it.endsWith("Breadcrumbs.svelte") },
            "without routes there is nothing to build the trail from",
        )
        val withRoutes = LibrarySpec(null, null, false, null, 5173, "app.generated", components = true, routes = true)
        val crumbs = componentFiles(withRoutes).getValue("$COMPONENTS_DIR/Breadcrumbs.svelte")
        assertContains(crumbs, "import { breadcrumbs, type Crumb } from '#routes';")
        assertContains(crumbs, "<span aria-current=\"page\">{crumb.title}</span>")
        assertContains(crumbs, ".ktor-svelte-crumbs-list li + li::before {")
    }

    @Test
    fun `the data table loads pages through the route's own function and types its columns from the items`() {
        val table = componentFiles(spec(components = true, withDaisy = true)).getValue("$COMPONENTS_DIR/DataTable.svelte")
        assertContains(table, "<script lang=\"ts\" generics=\"T, Q extends { cursor?: string } = { cursor?: string }\">")
        assertContains(table, "load: (query: Q) => Promise<PageOf<T>>;")
        assertContains(
            table,
            "| { key: keyof T & string; label: string; text?: (item: T) => string; class?: string; " +
                "sort?: boolean | string }",
        )
        assertContains(table, "<th scope=\"col\" class={column.class} aria-sort={ariaSort(column)}>")
        assertContains(table, "export function reload(): Promise<void> {")
        assertContains(table, "<table class=\"table\" aria-busy={busy} aria-rowcount={virtual ? rows.length + 1 : undefined}>")
        assertContains(table, "<p class=\"text-error py-2 text-sm\" role=\"alert\">")
        assertFalse("<style>" in table)
        val plain = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/DataTable.svelte")
        assertContains(plain, "<table class=\"ktor-svelte-table\" aria-busy={busy} aria-rowcount={virtual ? rows.length + 1 : undefined}>")
        assertContains(plain, ".ktor-svelte-table-pager {")
        assertFalse("{{" in plain)
    }

    @Test
    fun `the error page comes with its route, the hook that fills it and the type of what it reads`() {
        val files = frontendFiles(spec(components = true), null, false)
        assertEquals(
            "<!-- $GENERATED_MARKER -->\n<!-- See https://nijasc.github.io/ktor-svelte/features/components -->\n" +
                "<script lang=\"ts\">\n    import ErrorPage from '#components/ErrorPage.svelte';\n</script>\n\n<ErrorPage />\n",
            files.getValue(ERROR_ROUTE),
        )
        assertEquals(
            "// $GENERATED_MARKER\n// See https://nijasc.github.io/ktor-svelte/features/frontend-libraries\n" +
                "export { handleError } from './lib/ktor-svelte/errors';\n",
            files.getValue(CLIENT_HOOKS),
        )
        assertContains(
            files.getValue("$GENERATED_DIR/errors.ts"),
            "export function handleError(input: { error: unknown; kind?: string; status?: number }): PageErrorDetails | undefined {",
        )
        assertContains(files.getValue("$GENERATED_DIR/app-error.d.ts"), "interface Error {")

        val withToasts = frontendFiles(spec(components = true).copy(toasts = true), null, false).getValue(CLIENT_HOOKS)
        assertContains(withToasts, "client.apiConfig.onError = toastApiError;")
        assertTrue(withToasts.endsWith(";\n\nexport { handleError } from './lib/ktor-svelte/errors';\n"), withToasts.takeLast(120))
        val toastsOnly = frontendFiles(spec(components = false).copy(toasts = true), null, false)
        assertFalse("handleError" in toastsOnly.getValue(CLIENT_HOOKS))
        assertFalse(ERROR_ROUTE in toastsOnly)
    }

    @Test
    fun `the error page speaks English until the app's messages have its keys`() {
        val english = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/ErrorPage.svelte")
        assertContains(english, "status === 404 ? 'This page does not exist.' : status === 403 ? 'You are not allowed to see this page.'")
        assertContains(english, ">Request ID: <code>{requestId}</code></p>")
        assertContains(english, "<a class=\"ktor-svelte-error-home\" href={home}>Back to the start page</a>")
        assertFalse("#i18n" in english)

        val catalog = MessageCatalog(mapOf("en" to mapOf("error-not-found" to "Gone.", "error-home" to "Home", "title" to "App")))
        val translated = componentFiles(spec(components = true, withDaisy = true), catalog).getValue("$COMPONENTS_DIR/ErrorPage.svelte")
        assertContains(translated, "    import { m } from '#i18n';\n")
        assertContains(translated, "status === 404 ? m.errorNotFound() : status === 403 ? 'You are not allowed to see this page.'")
        assertContains(translated, "<a class=\"btn btn-primary\" href={home}>{m.errorHome()}</a>")
        assertFalse("{{" in translated)
    }

    @Test
    fun `the theme and language switches exist only when there is something to switch`() {
        val i18n = I18nSpec(listOf("en", "de"), "en", io.github.nijasc.ktor.svelte.gradle.LocaleStrategy.Cookie)
        val plain = componentFiles(spec(components = true))
        assertFalse("$COMPONENTS_DIR/ThemeToggle.svelte" in plain)
        assertFalse("$COMPONENTS_DIR/LocaleSwitch.svelte" in plain)

        val themed = componentFiles(spec(components = true, withDaisy = true))
        val toggle = themed.getValue("$COMPONENTS_DIR/ThemeToggle.svelte")
        assertContains(toggle, "import { defaultTheme, getTheme, setTheme, themes, type ThemeName } from '../theme.js';")
        assertContains(toggle, "{#if all.length === 2}")
        assertFalse("$COMPONENTS_DIR/LocaleSwitch.svelte" in themed)

        val translated = componentFiles(spec(components = true).copy(i18n = i18n))
        val switch = translated.getValue("$COMPONENTS_DIR/LocaleSwitch.svelte")
        assertContains(switch, "import { defaultLocale, getLocale, locales, setLocale, type Locale } from '../i18n.js';")
        assertContains(switch, "new Intl.DisplayNames([of], { type: 'language' }).of(of) ?? of")
        assertContains(switch, "class={['ktor-svelte-locale-switch', className]}")
        assertFalse("$COMPONENTS_DIR/ThemeToggle.svelte" in translated)
        val ago = translated.getValue("$COMPONENTS_DIR/TimeAgo.svelte")
        assertContains(ago, "import { formatDateTime, timeAgo } from '../format.js';")
        assertContains(ago, "timer = setInterval(() => (now = Date.now()), TICK);")
        assertContains(ago, "<time class={className} datetime={date.toISOString()} title={formatDateTime(date)}>")
        assertFalse("$COMPONENTS_DIR/TimeAgo.svelte" in plain)
        val both = componentFiles(spec(components = true, withDaisy = true).copy(i18n = i18n))
        assertContains(both.getValue("$COMPONENTS_DIR/LocaleSwitch.svelte"), "class={['select select-sm', className]}")
        val guide = assistantGuide(spec(components = true, withDaisy = true).copy(i18n = i18n), null)
        assertContains(guide, "`ThemeToggle.svelte`")
        assertContains(guide, "`LocaleSwitch.svelte`")
        assertFalse("ThemeToggle" in assistantGuide(spec(components = true), null))
    }

    @Test
    fun `the navigation bar follows SvelteKit's navigation and takes the theme's color`() {
        val plain = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/NavigationProgress.svelte")
        assertContains(plain, "import { navigating } from '\$app/state';")
        assertContains(plain, "if (navigating.to === null) return;")
        assertContains(plain, "role=\"progressbar\"")
        assertContains(plain, "background: var(--ktor-svelte-progress, currentColor);")
        assertContains(plain, "@media (prefers-reduced-motion: reduce) {")
        val themed = componentFiles(spec(components = true, withDaisy = true)).getValue("$COMPONENTS_DIR/NavigationProgress.svelte")
        assertContains(themed, "background: var(--ktor-svelte-progress, var(--color-primary));")
        assertFalse("{{" in themed)
    }

    @Test
    fun `view transitions animate client-side navigations unless motion is reduced`() {
        val transitions = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/ViewTransitions.svelte")
        assertContains(transitions, "import { onNavigate, type OnNavigate } from '\$app/navigation';")
        assertContains(transitions, "if (!document.startViewTransition) return;")
        assertContains(transitions, "matchMedia('(prefers-reduced-motion: reduce)').matches || skip(navigation)")
        assertContains(transitions, "navigation.from?.url.pathname === navigation.to?.url.pathname")
        assertContains(transitions, "await navigation.complete.catch(() => undefined);")
    }

    @Test
    fun `the file drop sends each file through the route's own function and shows what came of it`() {
        val drop = componentFiles(spec(components = true, withDaisy = true)).getValue("$COMPONENTS_DIR/FileDrop.svelte")
        assertContains(drop, "<script lang=\"ts\" generics=\"T\">")
        assertContains(drop, "upload: (file: File, options: RequestOptions) => Promise<T>;")
        assertContains(drop, "const accept = \$derived(rules?.types?.join(','));")
        assertContains(drop, "onUploadProgress: ({ loaded, total }) => change(item, { progress: total ? loaded / total : 0 })")
        assertContains(drop, "preview: file.type.startsWith('image/') ? URL.createObjectURL(file) : undefined,")
        assertContains(
            drop,
            "<input id={inputId} class=\"file-input w-full\" type=\"file\" {multiple} {accept} {disabled} onchange={picked} />",
        )
        assertContains(
            drop,
            "class={['border-base-300 rounded-box grid gap-2 border-2 border-dashed p-4', over && 'border-primary bg-base-200', className]}",
        )
        assertFalse("<style>" in drop)
        val plain = componentFiles(spec(components = true)).getValue("$COMPONENTS_DIR/FileDrop.svelte")
        assertContains(plain, "class={['ktor-svelte-drop', over && 'ktor-svelte-drop-over', className]}")
        assertContains(plain, ".ktor-svelte-drop-over {")
        assertFalse("{{" in plain)
    }

    @Test
    fun `the components folder gets an import alias and a place in the assistant guide`() {
        val imports = updatedPackageJson(emptyMap(), spec(components = true))["imports"] as Map<*, *>
        assertEquals("./src/lib/ktor-svelte/components/*", imports["#components/*"])
        val without =
            updatedPackageJson(mapOf("imports" to mapOf("#components/*" to "./src/lib/ktor-svelte/components/*")), spec(components = false))
        assertFalse("#components/*" in (without["imports"] as Map<*, *>))
        assertContains(assistantGuide(spec(components = true), null), "import Field from '#components/Field.svelte'")
        assertFalse("#components" in assistantGuide(spec(components = false), null))
    }
}
