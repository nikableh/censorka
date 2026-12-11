package moe.nikableh.censorka.data.settings

import androidx.datastore.core.DataStore
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import moe.nikableh.censorka.domain.settings.Settings
import okio.IOException

interface SettingsRepository {
    /** Emits defaults when the file cannot be read. */
    val settings: Flow<Settings>

    /** Returns false when the change could not be written. */
    suspend fun update(transform: (Settings) -> Settings): Boolean
}

@Inject
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Settings>,
) : SettingsRepository {
    override val settings: Flow<Settings> =
        dataStore.data.catch { e ->
            if (e is IOException) emit(Settings()) else throw e
        }

    override suspend fun update(transform: (Settings) -> Settings): Boolean =
        try {
            dataStore.updateData(transform)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            false
        }
}
