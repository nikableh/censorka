package moe.nikableh.censorka.shell

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.MainActivity
import moe.nikableh.censorka.R
import moe.nikableh.censorka.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OutsideRequestTest {
    private val image = Uri.parse("content://media/external/images/media/7")

    @Test
    fun shareTakesTheStreamExtra() {
        val intent = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, image)
        assertEquals(OutsideRequest.Image(image.toString()), intent.outsideRequest())
    }

    @Test
    fun shareFallsBackToTheClip() {
        val intent = Intent(Intent.ACTION_SEND).setType("image/png")
        intent.clipData = ClipData.newRawUri(null, image)
        assertEquals(OutsideRequest.Image(image.toString()), intent.outsideRequest())
    }

    @Test
    fun editTakesTheData() {
        val intent = Intent(Intent.ACTION_EDIT).setDataAndType(image, "image/jpeg")
        assertEquals(OutsideRequest.Image(image.toString()), intent.outsideRequest())
    }

    @Test
    fun fileUrisAreRefused() {
        val file = Uri.parse("file:///data/data/moe.nikableh.censorka/files/draft/source")
        assertNull(Intent(Intent.ACTION_EDIT).setDataAndType(file, "image/jpeg").outsideRequest())
        assertNull(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, file).outsideRequest())
    }

    @Test
    fun relaunchFromRecentsCarriesNoRequest() {
        val intent =
            Intent(Intent.ACTION_EDIT)
                .setDataAndType(image, "image/jpeg")
                .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(intent.outsideRequest())
    }

    @Test
    fun plainLaunchCarriesNoRequest() {
        assertNull(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).outsideRequest())
    }

    @Test
    fun shortcutActionsAskToPickOrPaste() {
        assertEquals(OutsideRequest.PickImage, Intent(OutsideRequest.ACTION_OPEN_IMAGE).outsideRequest())
        assertEquals(OutsideRequest.PasteImage, Intent(OutsideRequest.ACTION_PASTE_IMAGE).outsideRequest())
    }

    @Test
    fun shortcutsXmlNamesTheseActionsAndThisActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intents = mutableListOf<List<String?>>()
        val parser = context.resources.getXml(R.xml.shortcuts)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "intent") {
                // Raw values, because the system reads this file without the app's resources
                intents +=
                    listOf("action", "targetPackage", "targetClass").map {
                        parser.getAttributeValue(ANDROID_NAMESPACE, it)
                    }
            }
        }
        val expected =
            listOf(OutsideRequest.ACTION_OPEN_IMAGE, OutsideRequest.ACTION_PASTE_IMAGE).map {
                listOf(it, context.packageName, MainActivity::class.java.name)
            }
        assertEquals(expected, intents)
    }

    @Test
    fun upFromAppInfoSettingsOpensSettingsOnce() {
        val up = Intent(Intent.ACTION_APPLICATION_PREFERENCES)
        assertTrue(up.opensSettings())
        assertFalse(Intent(up).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY).opensSettings())
        assertFalse(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).opensSettings())
    }

    @Test
    fun appInfoFindsTheSettingsActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // The lookup AOSP Settings makes before it shows "Additional settings in the app"
        val intent = Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(context.packageName)
        val found =
            context.packageManager
                .resolveActivity(intent, 0)
                ?.activityInfo
                ?.name
        assertEquals(SettingsActivity::class.java.name, found)
    }

    @Test
    fun savedFormReadsBack() {
        listOf(OutsideRequest.Image(image.toString()), OutsideRequest.PickImage, OutsideRequest.PasteImage).forEach {
            assertEquals(it, OutsideRequest.decode(it.encode()))
        }
        assertNull(OutsideRequest.decode(null))
    }
}

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
