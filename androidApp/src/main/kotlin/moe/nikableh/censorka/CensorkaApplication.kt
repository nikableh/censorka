package moe.nikableh.censorka

import android.app.Application
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.Dispatchers
import moe.nikableh.censorka.di.AppGraph
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.platform.AndroidExportFlattener
import moe.nikableh.censorka.platform.AndroidPhotoDecoder
import moe.nikableh.censorka.platform.AndroidPhotoEncoder
import moe.nikableh.censorka.platform.AndroidPhotoSaver
import moe.nikableh.censorka.platform.AndroidSourceImporter
import moe.nikableh.censorka.platform.AndroidSourceRegionReaders
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.platform.AppPaths
import moe.nikableh.censorka.render.AndroidMaskRasterizer

class CensorkaApplication : Application() {
    /** The editor preview copies and transforms bitmaps on [AppDispatchers.compute]. */
    val dispatchers = AppDispatchers(io = Dispatchers.IO, compute = Dispatchers.Default)

    /** The editor decodes its preview through this. Stateless, so one instance serves the graph and the app. */
    val photoDecoder: AndroidPhotoDecoder by lazy { AndroidPhotoDecoder(dispatchers) }

    val graph: AppGraph by lazy {
        val rasterizer = AndroidMaskRasterizer()
        val regionReaders = AndroidSourceRegionReaders(dispatchers)
        // The flattener is a graph input, so it cannot take the graph's renderer. Both are stateless
        val flattener =
            AndroidExportFlattener(
                RedactionRenderer(rasterizer, dispatchers),
                SourceSamplers(regionReaders, rasterizer, dispatchers),
                dispatchers,
            )
        createGraphFactory<AppGraph.Factory>().create(
            paths =
                AppPaths(
                    settingsFile = filesDir.resolve("settings.json").absolutePath,
                    draftDir = noBackupFilesDir.resolve("draft").absolutePath,
                    templatesFile = noBackupFilesDir.resolve("templates.json").absolutePath,
                    exportCacheDir = cacheDir.resolve("exports").absolutePath,
                    crashReportFile = noBackupFilesDir.resolve("crash-report.txt").absolutePath,
                ),
            appInfo = AppInfo(versionName = BuildConfig.VERSION_NAME, commit = BuildConfig.COMMIT),
            dispatchers = dispatchers,
            sourceImporter = AndroidSourceImporter(this, dispatchers),
            photoDecoder = photoDecoder,
            maskRasterizer = rasterizer,
            sourceRegionReaders = regionReaders,
            exportFlattener = flattener,
            photoEncoder = AndroidPhotoEncoder(dispatchers),
            photoSaver = AndroidPhotoSaver(this, dispatchers),
        )
    }
}
