package moe.nikableh.censorka.platform

import kotlinx.coroutines.CoroutineDispatcher

/** Absolute paths the platform hands to shared code. */
class AppPaths(
    val settingsFile: String,
    /** Folder of the autosaved draft. A damaged draft is moved aside next to it. */
    val draftDir: String,
    val templatesFile: String,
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
