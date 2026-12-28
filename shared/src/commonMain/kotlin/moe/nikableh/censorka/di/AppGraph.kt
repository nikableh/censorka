package moe.nikableh.censorka.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntoMap
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.nikableh.censorka.data.crash.CrashReportRepository
import moe.nikableh.censorka.data.crash.FileCrashReportRepository
import moe.nikableh.censorka.data.crash.ProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.FileDraftRepository
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.export.ExportFlattener
import moe.nikableh.censorka.data.export.ExportMetadata
import moe.nikableh.censorka.data.export.FileExportCache
import moe.nikableh.censorka.data.export.FileExportMetadata
import moe.nikableh.censorka.data.export.ImageResizer
import moe.nikableh.censorka.data.export.PhotoEncoder
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.image.FilePhotoCaptures
import moe.nikableh.censorka.data.image.PhotoCaptures
import moe.nikableh.censorka.data.image.PhotoDecoder
import moe.nikableh.censorka.data.image.SharedFileUris
import moe.nikableh.censorka.data.image.SourceImporter
import moe.nikableh.censorka.data.settings.DataStoreSettingsRepository
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.data.settings.SettingsSerializer
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.domain.id.RandomIdGenerator
import moe.nikableh.censorka.domain.render.MaskRasterizer
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.SourceRegionReaders
import moe.nikableh.censorka.domain.render.SourceSamplers
import moe.nikableh.censorka.domain.render.TextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.text.FontLibrary
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.platform.AppPaths
import moe.nikableh.censorka.ui.about.AboutViewModel
import moe.nikableh.censorka.ui.editor.EditorViewModel
import moe.nikableh.censorka.ui.export.ExportPreviewViewModel
import moe.nikableh.censorka.ui.export.ExportViewModel
import moe.nikableh.censorka.ui.settings.SettingsViewModel
import moe.nikableh.censorka.ui.shell.ShellViewModel
import moe.nikableh.censorka.ui.start.StartViewModel
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.reflect.KClass

@DependencyGraph(AppScope::class)
interface AppGraph : ViewModelGraph {
    /** The editor preview draws through this. Export builds its own from the same platform parts. */
    val redactionRenderer: RedactionRenderer

    /** Full resolution reads for smart fill and the eyedropper, one sampler per open image. */
    val sourceSamplers: SourceSamplers

    val textPainter: TextPainter

    @Binds
    val CensorkaViewModelFactory.bind: MetroViewModelFactory

    @Binds
    val DataStoreSettingsRepository.bind: SettingsRepository

    @Binds
    val RandomIdGenerator.bind: IdGenerator

    @Binds
    val FileExportCache.bind: ExportCache

    @Binds
    val FileExportMetadata.bind: ExportMetadata

    @Binds
    val FilePhotoCaptures.bind: PhotoCaptures

    @Binds
    @IntoMap
    @ViewModelKey
    val ShellViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ViewModelAssistedFactoryKey(StartViewModel::class)
    val StartViewModelFactory.bind: ViewModelAssistedFactory

    @Binds
    @IntoMap
    @ViewModelKey
    val SettingsViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ViewModelKey
    val AboutViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ManualViewModelAssistedFactoryKey(EditorViewModelFactory::class)
    val EditorViewModelFactory.bind: ManualViewModelAssistedFactory

    @Binds
    @IntoMap
    @ManualViewModelAssistedFactoryKey(ExportViewModelFactory::class)
    val ExportViewModelFactory.bind: ManualViewModelAssistedFactory

    @Binds
    @IntoMap
    @ManualViewModelAssistedFactoryKey(ExportPreviewViewModelFactory::class)
    val ExportPreviewViewModelFactory.bind: ManualViewModelAssistedFactory

    @Provides
    @SingleIn(AppScope::class)
    fun appScope(dispatchers: AppDispatchers): CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    @Provides
    fun fileSystem(): FileSystem = FileSystem.SYSTEM

    // Each store holds its own write lock, so the whole app must share one instance.
    @Provides
    @SingleIn(AppScope::class)
    fun draftRepository(
        fileSystem: FileSystem,
        paths: AppPaths,
        dispatchers: AppDispatchers,
        ids: IdGenerator,
    ): DraftRepository = FileDraftRepository(fileSystem, paths, dispatchers, ids)

    @Provides
    @SingleIn(AppScope::class)
    fun autosaver(
        repository: DraftRepository,
        scope: CoroutineScope,
    ): Autosaver = Autosaver(repository, scope)

    // Holds the trigger that rereads the report after a dismiss
    @Provides
    @SingleIn(AppScope::class)
    fun crashReports(
        fileSystem: FileSystem,
        paths: AppPaths,
        dispatchers: AppDispatchers,
    ): FileCrashReportRepository = FileCrashReportRepository(fileSystem, paths, dispatchers)

    @Binds
    val FileCrashReportRepository.bind: CrashReportRepository

    @Provides
    @SingleIn(AppScope::class)
    fun settingsStore(
        fileSystem: FileSystem,
        paths: AppPaths,
        scope: CoroutineScope,
    ): DataStore<Settings> =
        DataStoreFactory.create(
            storage = OkioStorage(fileSystem, SettingsSerializer) { paths.settingsFile.toPath() },
            corruptionHandler = ReplaceFileCorruptionHandler { Settings() },
            scope = scope,
        )

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides paths: AppPaths,
            @Provides appInfo: AppInfo,
            @Provides dispatchers: AppDispatchers,
            @Provides sourceImporter: SourceImporter,
            @Provides sharedFileUris: SharedFileUris,
            @Provides photoDecoder: PhotoDecoder,
            @Provides maskRasterizer: MaskRasterizer,
            @Provides textPainter: TextPainter,
            @Provides fontLibrary: FontLibrary,
            @Provides sourceRegionReaders: SourceRegionReaders,
            @Provides exportFlattener: ExportFlattener,
            @Provides imageResizer: ImageResizer,
            @Provides photoEncoder: PhotoEncoder,
            @Provides photoSaver: PhotoSaver,
            @Provides processExits: ProcessExits,
        ): AppGraph
    }
}

@Inject
@SingleIn(AppScope::class)
class CensorkaViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders: Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>,
) : MetroViewModelFactory()

/** Start keeps a waiting share in saved state, so the app's Route asks for it through `assistedMetroViewModel()`. */
@AssistedFactory
fun interface StartViewModelFactory : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): StartViewModel = create(extras.createSavedStateHandle())

    fun create(
        @Assisted savedState: SavedStateHandle,
    ): StartViewModel
}

/** The three screens of one image take its draft from their navigation key. */
@AssistedFactory
fun interface EditorViewModelFactory : ManualViewModelAssistedFactory {
    fun create(draftId: DraftId): EditorViewModel
}

@AssistedFactory
fun interface ExportViewModelFactory : ManualViewModelAssistedFactory {
    fun create(draftId: DraftId): ExportViewModel
}

@AssistedFactory
fun interface ExportPreviewViewModelFactory : ManualViewModelAssistedFactory {
    fun create(draftId: DraftId): ExportPreviewViewModel
}
