package moe.nikableh.censorka.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Writes the committed profiles. docs/architecture.md has the command. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @get:Rule
    val image = SeededImage()

    @Test
    fun startup() =
        rule.collect(packageName = APP, includeInStartupProfile = true) {
            device.resetApp()
            pressHome()
            startActivityAndWait()
            device.waitFor(By.text("Open image"))
        }

    @Test
    fun sharedImageStartup() =
        rule.collect(packageName = APP, includeInStartupProfile = true) {
            device.resetApp()
            pressHome()
            shareToApp(image.uri)
            device.waitForEditor()
        }

    @Test
    fun firstRun() =
        rule.collect(packageName = APP) {
            device.resetApp()
            pressHome()
            startActivityAndWait()
            device.waitFor(By.text("Open image"))
            shareToApp(image.uri)
            device.waitForEditor()

            device.tap(By.desc("Brush"))
            device.stroke(0.40f)
            device.tap(By.descStartsWith("Redaction style"))
            device.tap(By.text("Pixelate"))
            device.pressBack()
            device.waitForIdle()
            device.stroke(0.50f)
            device.tap(By.desc("Ruler"))
            // Comes down onto the ruler's band in the middle of the image
            device.stroke(0.47f)
            device.tap(By.desc("Ruler"))
            device.tap(By.desc("Select"))
            device.stroke(0.55f)
            device.tap(By.desc("Crop and straighten"))
            device.tap(By.desc("Cancel crop"))
            device.tap(By.desc("Undo"))
            device.tap(By.text("Export"))
            device.tap(By.desc("Copy to clipboard"))
        }

    private fun UiDevice.stroke(height: Float) {
        val y = (displayHeight * height).toInt()
        swipe(displayWidth / 3, y, displayWidth / 2, y + displayHeight / 50, 20)
        waitForIdle()
    }
}
