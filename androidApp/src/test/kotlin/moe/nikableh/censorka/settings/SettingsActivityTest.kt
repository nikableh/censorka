package moe.nikableh.censorka.settings

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class SettingsActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun arrowGoesBackToTheCallerAndOpensNothing() {
        val activity = compose.activity
        val arrow = hasContentDescription(activity.getString(R.string.action_back))
        // The first frame waits for the settings file
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(arrow).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(arrow).performClick()
        compose.runOnIdle {
            assertTrue(activity.isFinishing)
            assertNull(shadowOf(activity).nextStartedActivity)
        }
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
}
