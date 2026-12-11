package moe.nikableh.censorka.data.settings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.settings.Settings

class FakeSettingsRepository(
    initial: Settings = Settings(),
) : SettingsRepository {
    val state = MutableStateFlow(initial)
    var failWrites = false

    override val settings: Flow<Settings> = state

    override suspend fun update(transform: (Settings) -> Settings): Boolean {
        if (failWrites) return false
        state.value = transform(state.value)
        return true
    }
}
