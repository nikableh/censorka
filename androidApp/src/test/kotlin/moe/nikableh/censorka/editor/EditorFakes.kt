package moe.nikableh.censorka.editor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.data.template.TemplateRepository
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.template.Template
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

/** Templates in memory, new ones first, as the file repository keeps them. */
class MemoryTemplateRepository(
    initial: List<Template> = emptyList(),
) : TemplateRepository {
    val state = MutableStateFlow(initial)

    override val templates: Flow<List<Template>> = state

    override suspend fun add(template: Template): Boolean {
        state.value = listOf(template) + state.value
        return true
    }

    override suspend fun rename(
        id: String,
        name: String,
    ): Boolean {
        state.value = state.value.map { if (it.id == id) it.copy(name = name.trim()) else it }
        return true
    }

    override suspend fun delete(id: String): Boolean {
        state.value = state.value.filterNot { it.id == id }
        return true
    }

    override suspend fun restore(
        template: Template,
        index: Int,
    ): Boolean {
        state.value = state.value.toMutableList().apply { add(index.coerceIn(0, size), template) }
        return true
    }
}

class MemorySettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(Settings())

    override val settings: Flow<Settings> = state

    override suspend fun update(transform: (Settings) -> Settings): Boolean {
        state.value = transform(state.value)
        return true
    }
}
