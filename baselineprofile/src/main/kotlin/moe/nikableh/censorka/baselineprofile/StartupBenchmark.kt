package moe.nikableh.censorka.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val IMAGE_FRAME_MS = 2_000L

/**
 * Cold starts to the start screen and to an open image, with and without the Baseline Profile. Time to full display
 * of a shared image ends when the editor has drawn it. Only a physical device gives timings worth comparing.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val image = SeededImage()

    @Test
    fun startWithoutProfile() = measure(CompilationMode.None()) { startScreen() }

    @Test
    fun startWithProfile() = measure(profile) { startScreen() }

    @Test
    fun openImageWithoutProfile() = measure(CompilationMode.None()) { openImage() }

    @Test
    fun openImageWithProfile() = measure(profile) { openImage() }

    private val profile = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)

    private fun MacrobenchmarkScope.startScreen() {
        startActivityAndWait()
        device.waitFor(By.text("Open image"))
    }

    private fun MacrobenchmarkScope.openImage() {
        shareToApp(image.uri)
        device.waitForEditor()
        // The editor shows before its image, and a trace cut before the image's frame has no time to full display
        SystemClock.sleep(IMAGE_FRAME_MS)
    }

    private fun measure(
        mode: CompilationMode,
        start: MacrobenchmarkScope.() -> Unit,
    ) = rule.measureRepeated(
        packageName = APP,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = 10,
        setupBlock = {
            device.resetApp()
            pressHome()
        },
        measureBlock = start,
    )
}
