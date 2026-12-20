package moe.nikableh.censorka.shell

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    fun savedFormReadsBack() {
        val request = OutsideRequest.Image(image.toString())
        assertEquals(request, OutsideRequest.decode(request.encode()))
        assertNull(OutsideRequest.decode(null))
    }
}
