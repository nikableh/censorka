package moe.nikableh.censorka.platform

import kotlinx.coroutines.CoroutineDispatcher

/** Absolute paths the platform hands to shared code. */
class AppPaths(
    val settingsFile: String,
)

/** Build facts shown on About. */
class AppInfo(
    val versionName: String,
    val commit: String,
)

class AppDispatchers(
    val io: CoroutineDispatcher,
)
