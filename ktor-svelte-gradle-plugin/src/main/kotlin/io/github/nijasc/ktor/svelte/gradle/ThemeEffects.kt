package io.github.nijasc.ktor.svelte.gradle

import io.github.nijasc.ktor.svelte.gradle.libraries.DaisySpec

private const val GLASS_SURFACES = ".card, .modal-box, .dropdown-content, .navbar, .stats, .collapse, .list, .timeline-box"
private const val GLASS_FIELDS = ".input, .select, .textarea"
private val TRANSLUCENT = Regex("""\s*/\s*[0-9.]+\)$""")

private class Glass(
    val backdrop: List<String>,
    val highlight: String,
    val edge: String,
    val glow: String,
)

private fun glassRules(glass: Glass): String =
    buildString {
        append("    background-image: ${glass.backdrop.joinToString(", ")};\n")
        append("    background-attachment: fixed;\n")
        append("    & :is($GLASS_SURFACES) {\n")
        append("        backdrop-filter: blur(20px) saturate(170%);\n")
        append("        -webkit-backdrop-filter: blur(20px) saturate(170%);\n")
        append("        box-shadow: inset 0 1px 0 0 ${glass.highlight}, 0 0 0 1px ${glass.edge}, 0 16px 40px -20px ${glass.glow};\n")
        append("    }\n")
        append("    & :is($GLASS_FIELDS) {\n")
        append("        backdrop-filter: blur(12px);\n")
        append("        -webkit-backdrop-filter: blur(12px);\n")
        append("    }\n")
        append("    & ::selection {\n")
        append("        background-color: color-mix(in oklab, var(--color-primary) 40%, transparent);\n")
        append("    }\n")
    }

private val THEME_EFFECTS: Map<String, String> =
    mapOf(
        DaisyTheme.Alien.cssName to
            glassRules(
                Glass(
                    backdrop =
                        listOf(
                            "radial-gradient(60rem 40rem at 0% 0%, oklch(0.88 0.16 142 / 0.55), transparent 65%)",
                            "radial-gradient(50rem 36rem at 100% 10%, oklch(0.86 0.1 195 / 0.5), transparent 65%)",
                            "radial-gradient(44rem 32rem at 60% 110%, oklch(0.82 0.12 300 / 0.35), transparent 65%)",
                        ),
                    highlight = "oklch(1 0 0 / 0.75)",
                    edge = "oklch(1 0 0 / 0.5)",
                    glow = "oklch(0.45 0.14 150 / 0.45)",
                ),
            ),
        DaisyTheme.AlienDark.cssName to
            glassRules(
                Glass(
                    backdrop =
                        listOf(
                            "radial-gradient(60rem 40rem at 0% 0%, oklch(0.5 0.2 142 / 0.4), transparent 65%)",
                            "radial-gradient(50rem 36rem at 100% 10%, oklch(0.45 0.12 195 / 0.35), transparent 65%)",
                            "radial-gradient(44rem 32rem at 60% 110%, oklch(0.42 0.16 300 / 0.3), transparent 65%)",
                        ),
                    highlight = "oklch(1 0 0 / 0.12)",
                    edge = "oklch(0.87 0.24 142 / 0.14)",
                    glow = "oklch(0.87 0.24 142 / 0.25)",
                ),
            ),
    )

private fun opaque(value: String): String = value.replace(TRANSLUCENT, ")")

private fun solidColors(theme: DaisyCustomTheme): String =
    theme.colors
        .filter { (name, value) -> name.startsWith("color-") && TRANSLUCENT.containsMatchIn(value) }
        .entries
        .joinToString("") { (name, value) -> "    --$name: ${opaque(value)};\n" }

private fun scoped(
    selector: String,
    body: String,
    media: String?,
): String {
    val rule = "$selector {\n$body}\n"
    return if (media == null) rule else "@media $media {\n$rule}\n"
}

internal fun themeEffectsCss(daisy: DaisySpec): String {
    val themed = daisy.customThemes.filter { theme -> BUILT_IN_THEMES[theme.name] == theme && theme.name in THEME_EFFECTS }
    if (themed.isEmpty()) return ""
    val darkElsewhere = daisy.prefersDark != null && daisy.prefersDark != daisy.defaultTheme
    return buildString {
        append("@layer components {\n")
        themed.forEach { theme ->
            val effects = THEME_EFFECTS.getValue(theme.name)
            val scopes =
                buildList {
                    add("[data-theme='${theme.name}']" to null)
                    if (theme.name == daisy.defaultTheme) {
                        add(":root:not([data-theme])" to if (darkElsewhere) "(prefers-color-scheme: light)" else null)
                    }
                    if (theme.name == daisy.prefersDark && darkElsewhere) {
                        add(":root:not([data-theme])" to "(prefers-color-scheme: dark)")
                    }
                }
            val solid = solidColors(theme)
            scopes.forEach { (selector, media) ->
                append(scoped(selector, effects, media))
                if (solid.isNotEmpty()) {
                    append(scoped(selector, solid, "(prefers-reduced-transparency: reduce)").prependMedia(media))
                    append("@supports not (backdrop-filter: blur(1px)) {\n${scoped(selector, solid, media)}}\n")
                }
            }
        }
        append("}\n")
    }
}

private fun String.prependMedia(media: String?): String = if (media == null) this else "@media $media {\n$this}\n"
