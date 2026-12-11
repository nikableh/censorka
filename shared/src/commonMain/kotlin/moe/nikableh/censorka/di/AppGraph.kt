package moe.nikableh.censorka.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntoMap
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import moe.nikableh.censorka.data.settings.DataStoreSettingsRepository
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.data.settings.SettingsSerializer
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.platform.AppDispatchers
import moe.nikableh.censorka.platform.AppInfo
import moe.nikableh.censorka.platform.AppPaths
import moe.nikableh.censorka.ui.about.AboutViewModel
import moe.nikableh.censorka.ui.settings.SettingsViewModel
import moe.nikableh.censorka.ui.shell.ShellViewModel
import moe.nikableh.censorka.ui.start.StartViewModel
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.reflect.KClass

@DependencyGraph(AppScope::class)
interface AppGraph : ViewModelGraph {
    @Binds
    val CensorkaViewModelFactory.bind: MetroViewModelFactory

    @Binds
    val DataStoreSettingsRepository.bind: SettingsRepository

    @Binds
    @IntoMap
    @ViewModelKey
    val ShellViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ViewModelKey
    val StartViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ViewModelKey
    val SettingsViewModel.bind: ViewModel

    @Binds
    @IntoMap
    @ViewModelKey
    val AboutViewModel.bind: ViewModel

    @Provides
    @SingleIn(AppScope::class)
    fun appScope(dispatchers: AppDispatchers): CoroutineScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    @Provides
    @SingleIn(AppScope::class)
    fun settingsStore(
        paths: AppPaths,
        scope: CoroutineScope,
    ): DataStore<Settings> =
        DataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, SettingsSerializer) { paths.settingsFile.toPath() },
            corruptionHandler = ReplaceFileCorruptionHandler { Settings() },
            scope = scope,
        )

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides paths: AppPaths,
            @Provides appInfo: AppInfo,
            @Provides dispatchers: AppDispatchers,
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
