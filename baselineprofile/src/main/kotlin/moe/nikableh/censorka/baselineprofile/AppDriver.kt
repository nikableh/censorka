package moe.nikableh.censorka.baselineprofile

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.rules.ExternalResource

internal const val APP = "moe.nikableh.censorka"

private const val WAIT_MS = 20_000L
private const val SETTLE_MS = 100L

/** A made-up letter in the gallery, so no prepared phone is needed. It is deleted afterwards. */
class SeededImage : ExternalResource() {
    private val resolver = InstrumentationRegistry.getInstrumentation().context.contentResolver
    lateinit var uri: Uri
        private set

    override fun before() {
        val values =
            ContentValues().apply {
                // The gallery refuses a name again for a moment after its image was deleted
                put(MediaStore.Images.Media.DISPLAY_NAME, "censorka-profile-${System.nanoTime()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            }
        uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        checkNotNull(resolver.openOutputStream(uri)).use { letter().compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    override fun after() {
        resolver.delete(uri, null, null)
    }

    private fun letter(): Bitmap {
        val bitmap = Bitmap.createBitmap(3000, 4000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f }
        for (line in 0 until 24) canvas.drawText("Line $line, account 4211 9876 0042", 300f, 400f + line * 140f, ink)
        return bitmap
    }
}

/** Deletes the app's data, so each run is a first run, and pins portrait and English, which the walk relies on. */
internal fun UiDevice.resetApp() {
    setOrientationPortrait()
    executeShellCommand("pm clear $APP")
    executeShellCommand("cmd locale set-app-locales $APP --locales en")
}

internal fun shareToApp(image: Uri) {
    val intent =
        Intent(Intent.ACTION_SEND)
            .setClassName(APP, "$APP.MainActivity")
            .setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, image)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(null, image)
    InstrumentationRegistry.getInstrumentation().context.startActivity(intent)
}

internal fun UiDevice.waitFor(selector: BySelector): UiObject2 =
    checkNotNull(wait(Until.findObject(By.copy(selector).pkg(APP)), WAIT_MS)) { "$selector is not on screen" }

/** Waits until the target stands still. A button moves with the keyboard, and Back misses a sheet that is still opening. */
internal fun UiDevice.waitUntilStill(selector: BySelector): UiObject2 {
    var before: Rect? = null
    while (true) {
        val target = waitFor(selector)
        val bounds =
            try {
                target.visibleBounds
            } catch (_: StaleObjectException) {
                // It left the screen, and may come back in another row
                null
            }
        if (bounds != null && bounds == before) return target
        before = bounds
        SystemClock.sleep(SETTLE_MS)
    }
}

internal fun UiDevice.tap(selector: BySelector) {
    waitUntilStill(selector).click()
    waitForIdle()
}

internal fun UiDevice.waitForEditor() {
    waitFor(By.text("Export"))
}
