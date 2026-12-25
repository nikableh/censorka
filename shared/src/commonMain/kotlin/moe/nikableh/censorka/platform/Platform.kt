package moe.nikableh.censorka.platform

import kotlinx.coroutines.CoroutineDispatcher

/** Absolute paths the platform hands to shared code. */
class AppPaths(
    val settingsFile: String,
    /** Folder of the autosaved draft. A damaged draft is moved aside next to it. */
    val draftDir: String,
    /** Encoded files for a save in progress and for Share and Copy. Cleared when the image closes and at app start. */
    val exportCacheDir: String,
    /** Photos the camera app is writing, until the draft has its copy. Never a cache, which Android may empty meanwhile. */
    val captureDir: String,
    /** Font files the user added for texts, offered to every image. */
    val fontsDir: String,
    /** The report of the last crash, written by the platform's uncaught exception handler. */
    val crashReportFile: String,
)

/** Build facts shown on About. */
class AppInfo(
    val versionName: String,
    val commit: String,
)

class AppDispatchers(
    val io: CoroutineDispatcher,
    /** CPU bound work such as rendering redactions. */
    val compute: CoroutineDispatcher,
)
