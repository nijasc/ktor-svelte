package io.github.nijasc.ktor.svelte.gradle

import io.github.nijasc.ktor.svelte.gradle.libraries.LibrarySpec
import io.github.nijasc.ktor.svelte.gradle.libraries.frontendFiles
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BuiltInThemesTest {
    private val shadcn = listOf(DaisyTheme.ShadcnLight.cssName, DaisyTheme.ShadcnDark.cssName)

    @Test
    fun `shadcn themes become custom themes with light default and dark preference`() {
        val spec = daisySpecOf(shadcn, emptyList(), null, null)
        assertEquals(emptyList(), spec.themes)
        assertEquals(shadcn, spec.allThemes)
        assertEquals("shadcn-light", spec.defaultTheme)
        assertEquals("shadcn-dark", spec.prefersDark)
    }

    @Test
    fun `shadcn mixes with built-in and user themes`() {
        val brand = DaisyCustomTheme("brand", "light", mapOf("color-primary" to "#6b57ff"))
        val spec = daisySpecOf(listOf("cupcake") + shadcn, listOf(brand), "brand", null)
        assertEquals(listOf("cupcake"), spec.themes)
        assertEquals(listOf("cupcake", "shadcn-light", "shadcn-dark", "brand"), spec.allThemes)
        assertEquals(listOf("shadcn-light", "cupcake"), daisySpecOf(listOf("shadcn-light", "cupcake"), emptyList(), null, null).allThemes)
        assertEquals("brand", spec.defaultTheme)
        assertEquals("shadcn-dark", spec.prefersDark)
    }

    @Test
    fun `without themes the daisy defaults stay`() {
        val spec = daisySpecOf(emptyList(), emptyList(), null, null)
        assertEquals(listOf("light", "dark"), spec.themes)
        assertEquals("dark", spec.prefersDark)
    }

    @Test
    fun `css and kotlin enum use the shadcn palette`() {
        val spec = LibrarySpec(null, daisySpecOf(shadcn, emptyList(), null, null), false, null, 5173, "io.github.nijasc.ktorsvelte")
        val css = frontendFiles(spec, null, false).getValue("src/lib/ktor-svelte/app.css")
        assertContains(css, "themes: false;")
        assertContains(css, "name: 'shadcn-light';\n    default: true;\n    prefersdark: false;\n    color-scheme: light;")
        assertContains(css, "name: 'shadcn-dark';\n    default: false;\n    prefersdark: true;\n    color-scheme: dark;")
        assertContains(css, "--color-primary: oklch(0.205 0 0);")
        assertContains(css, "--radius-box: 0.625rem;")
        assertFalse(css.contains("--default"))
    }

    private val pairs =
        listOf(
            DaisyTheme.Alien to DaisyTheme.AlienDark,
            DaisyTheme.Paper to DaisyTheme.PaperDark,
            DaisyTheme.Sakura to DaisyTheme.SakuraDark,
            DaisyTheme.Tide to DaisyTheme.TideDark,
            DaisyTheme.Ember to DaisyTheme.EmberDark,
        )

    private val roles = listOf("base", "primary", "secondary", "accent", "neutral", "info", "success", "warning", "error")

    @Test
    fun `every new theme comes as a light and a dark pair with a full palette`() {
        pairs.forEach { (light, dark) ->
            assertEquals("light", BUILT_IN_THEMES.getValue(light.cssName).colorScheme)
            assertEquals("dark", BUILT_IN_THEMES.getValue(dark.cssName).colorScheme)
            assertEquals(dark.cssName, darkPartnerOf(light.cssName))
            listOf(light, dark).forEach { theme ->
                val colors = BUILT_IN_THEMES.getValue(theme.cssName).colors
                roles.filter { it != "base" }.forEach { role ->
                    assertContains(colors.keys, "color-$role")
                    assertContains(colors.keys, "color-$role-content")
                }
                listOf("base-100", "base-200", "base-300", "base-content").forEach { assertContains(colors.keys, "color-$it") }
            }
        }
    }

    @Test
    fun `text on every color of the new themes is readable`() {
        val problems =
            pairs.flatMap { it.toList() }.flatMap { theme ->
                val colors = BUILT_IN_THEMES.getValue(theme.cssName).colors
                roles.mapNotNull { role ->
                    val background = colors.getValue(if (role == "base") "color-base-100" else "color-$role")
                    val text = colors.getValue("color-$role-content")
                    val ratio = contrast(background, text)
                    "${theme.cssName} $role: ${"%.2f".format(ratio)}".takeIf { ratio < 4.5 }
                }
            }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun `DaisyTheme entries give every theme with light first and dark for dark mode`() {
        val spec = daisySpecOf(DaisyTheme.entries.map { it.cssName }, emptyList(), null, null)
        assertEquals(DaisyTheme.entries.map { it.cssName }, spec.allThemes)
        assertEquals("light", spec.defaultTheme)
        assertEquals("dark", spec.prefersDark)
        assertEquals(BUILT_IN_THEMES.keys, spec.customThemes.map { it.name }.toSet())
    }

    @Test
    fun `the dark partner of the default theme is used for dark mode`() {
        assertEquals("alien-dark", daisySpecOf(listOf("alien", "alien-dark"), emptyList(), null, null).prefersDark)
        assertEquals("tide-dark", daisySpecOf(listOf("dark", "tide", "tide-dark"), emptyList(), "tide", null).prefersDark)
        assertEquals("dark", daisySpecOf(listOf("sakura", "dark"), emptyList(), null, null).prefersDark)
        assertEquals("ember-dark", daisySpecOf(listOf("alien", "alien-dark", "ember-dark"), emptyList(), null, "ember-dark").prefersDark)
    }

    @Test
    fun `alien themes add liquid glass that honours reduced transparency`() {
        val spec = LibrarySpec(null, daisySpecOf(listOf("alien", "alien-dark"), emptyList(), null, null), false, null, 5173, "app")
        val css = frontendFiles(spec, null, false).getValue("src/lib/ktor-svelte/app.css")
        assertContains(css, "--color-base-100: oklch(0.985 0.018 150 / 0.6);")
        assertContains(css, "--root-bg: oklch(0.97 0.03 150);")
        assertContains(css, "@layer components {\n[data-theme='alien'] {\n    background-image: radial-gradient(")
        assertContains(css, "@media (prefers-color-scheme: light) {\n:root:not([data-theme]) {")
        assertContains(css, "@media (prefers-color-scheme: dark) {\n:root:not([data-theme]) {")
        assertContains(css, "backdrop-filter: blur(20px) saturate(170%);")
        assertContains(
            css,
            "@media (prefers-reduced-transparency: reduce) {\n[data-theme='alien'] {\n    --color-base-100: oklch(0.985 0.018 150);",
        )
        assertContains(css, "@supports not (backdrop-filter: blur(1px)) {")
    }

    @Test
    fun `themes without effects and user themes named like them get no glass`() {
        val plain = LibrarySpec(null, daisySpecOf(listOf("tide", "tide-dark"), emptyList(), null, null), false, null, 5173, "app")
        assertFalse("@layer components" in frontendFiles(plain, null, false).getValue("src/lib/ktor-svelte/app.css"))
        val own = DaisyCustomTheme("alien", "light", mapOf("color-primary" to "#00ff00"))
        val mine = LibrarySpec(null, daisySpecOf(emptyList(), listOf(own), null, null), false, null, 5173, "app")
        assertFalse("@layer components" in frontendFiles(mine, null, false).getValue("src/lib/ktor-svelte/app.css"))
    }

    private fun contrast(
        first: String,
        second: String,
    ): Double {
        val (light, dark) = listOf(luminance(first), luminance(second)).sortedDescending()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun luminance(oklch: String): Double {
        val (lightness, chroma, hue) =
            oklch
                .removePrefix("oklch(")
                .substringBefore(")")
                .substringBefore("/")
                .trim()
                .split(' ')
                .filter { it.isNotEmpty() }
                .map { it.toDouble() }
        val a = chroma * cos(Math.toRadians(hue))
        val b = chroma * sin(Math.toRadians(hue))
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        val red = (4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s).coerceIn(0.0, 1.0)
        val green = (-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s).coerceIn(0.0, 1.0)
        val blue = (-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s).coerceIn(0.0, 1.0)
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue
    }
}
