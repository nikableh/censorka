package moe.nikableh.censorka

import android.app.Application
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.Dispatchers
import moe.nikableh.censorka.di.AppGraph
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AndroidSourceImporter
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.platform.AppPaths
import moe.nikableh.censorka.render.AndroidMaskRasterizer

class CensorkaApplication : Application() {
    val graph: AppGraph by lazy {
        val dispatchers = AppDispatchers(io = Dispatchers.IO, compute = Dispatchers.Default)
        createGraphFactory<AppGraph.Factory>().create(
            paths =
                AppPaths(
                    settingsFile = filesDir.resolve("settings.json").absolutePath,
                    draftDir = noBackupFilesDir.resolve("draft").absolutePath,
                    templatesFile = noBackupFilesDir.resolve("templates.json").absolutePath,
                ),
            appInfo = AppInfo(versionName = BuildConfig.VERSION_NAME, commit = BuildConfig.COMMIT),
            dispatchers = dispatchers,
            sourceImporter = AndroidSourceImporter(this, dispatchers),
            photoDecoder = AndroidPhotoDecoder(dispatchers),
            maskRasterizer = AndroidMaskRasterizer(),
        )
    }
}
