package moe.nikableh.censorka.editor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.settings.Settings
import okio.Source

/** Keeps the draft in memory, as the editor's Compose tests need it. */
class MemoryDraftRepository(
    draft: Draft?,
) : DraftRepository {
    val draft = MutableStateFlow(draft)

    override val status: Flow<DraftStatus> = MutableStateFlow(DraftStatus.None)
    override val sourcePath: String = "/draft/source"

    override suspend fun load(): Draft? = draft.value

    override suspend fun writeSource(source: Source): Boolean = true

    override suspend fun save(draft: Draft): Boolean {
        this.draft.value = draft
        return true
    }

    override suspend fun discard(): Boolean {
        draft.value = null
        return true
    }

    override suspend fun dismissDamaged(): Boolean = true
}

class MemorySettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(Settings())

    override val settings: Flow<Settings> = state

    override suspend fun update(transform: (Settings) -> Settings): Boolean {
        state.value = transform(state.value)
        return true
    }
}
