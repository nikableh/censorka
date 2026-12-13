package moe.nikableh.censorka

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules from CLAUDE.md that a text search can check. A failure means the code should change, not this test. */
class ProjectRulesTest {
    private val app = sources("src/main/kotlin")
    private val common = sources("../shared/src/commonMain/kotlin")
    private val platform = sources("../shared/src/androidMain/kotlin")
    private val screens = app.filterNot { "/theme/" in it.invariantSeparatorsPath }

    @Test
    fun screensUseThemeTokensForSizesAndColours() {
        screens
            // Holds Android's own limit for back gesture exclusion, not a size of ours
            .filterNot { it.name == "BackGestureExclusion.kt" }
            .mustNotContain(Regex("""(?<![\w.])(?!0\.(dp|sp)\b)\d+(\.\d+)?f?\.(dp|sp)\b"""), "Use a token from theme/")
        screens.mustNotContain(Regex("""Color\(0x[0-9A-Fa-f]+\)"""), "Use a colour from the theme")
    }

    @Test
    fun onlyRoutesAndTheShellKnowViewModels() {
        app
            .filterNot { it.name.endsWith("Route.kt") || it.name == "MainActivity.kt" }
            .mustNotContain(Regex("""^import .*ViewModel$"""), "Pass state and callbacks instead")
    }

    @Test
    fun commonCodeHasNoPlatformTypes() {
        common.mustNotContain(Regex("""^import (android|java|javax|androidx\.compose)\."""), "Put it behind an interface in androidMain")
    }

    @Test
    fun stateIsTheOnlyWayToReportToTheScreen() {
        (common + app).mustNotContain(Regex("""\b(MutableSharedFlow|SharedFlow|Channel)\s*[<(]"""), "Use a field in UiState")
    }

    @Test
    fun dispatchersAndScopesAreInjected() {
        (common + platform + app)
            .filterNot { it.name == "CensorkaApplication.kt" }
            .mustNotContain(
                Regex("""\bDispatchers\.(IO|Default|Main|Unconfined)\b|\bGlobalScope\b"""),
                "Take AppDispatchers or the app scope",
            )
    }

    @Test
    fun filesStayShort() {
        val long =
            (common + platform + app).mapNotNull { file ->
                val lines = file.readLines().size
                val limit = CEILINGS[file.name] ?: MAX_LINES
                if (lines > limit) "${file.name} has $lines lines, the limit is $limit" else null
            }
        assertTrue("Move one concern out, see docs/code-map.md\n" + long.joinToString("\n"), long.isEmpty())
    }

    private fun sources(path: String): List<File> {
        val files = File(path).walk().filter { it.extension == "kt" }.toList()
        assertTrue("No sources in $path", files.isNotEmpty())
        return files
    }

    private fun List<File>.mustNotContain(
        pattern: Regex,
        advice: String,
    ) {
        val found =
            flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (pattern.containsMatchIn(line)) "${file.name}:${index + 1} ${line.trim()}" else null
                }
            }
        assertTrue(advice + "\n" + found.joinToString("\n"), found.isEmpty())
    }

    private companion object {
        const val MAX_LINES = 700

        /** Files that were already longer. These only go down. */
        val CEILINGS =
            mapOf(
                "EditorViewModel.kt" to 1500,
                "EditorScreen.kt" to 1150,
                "OutlineOffset.kt" to 1050,
                "EditorChrome.kt" to 930,
                "SelectionChrome.kt" to 750,
            )
    }
}
