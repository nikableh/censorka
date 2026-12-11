package moe.nikableh.censorka.data.template

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.nikableh.censorka.domain.template.Template

/** Behaves as [FileTemplateRepository] does: new templates go first, names are trimmed, unknown or taken ids refuse. */
class FakeTemplateRepository(
    initial: List<Template> = emptyList(),
) : TemplateRepository {
    val state = MutableStateFlow(initial)
    var failWrites = false

    override val templates: Flow<List<Template>> = state

    override suspend fun add(template: Template): Boolean =
        write { list ->
            if (list.any { it.id == template.id }) {
                null
            } else {
                listOf(template) +
                    list
            }
        }

    override suspend fun rename(
        id: String,
        name: String,
    ): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return write { list -> if (list.none { it.id == id }) null else list.map { if (it.id == id) it.copy(name = trimmed) else it } }
    }

    override suspend fun delete(id: String): Boolean =
        write { list -> if (list.none { it.id == id }) null else list.filterNot { it.id == id } }

    override suspend fun restore(
        template: Template,
        index: Int,
    ): Boolean =
        write { list ->
            if (list.any { it.id == template.id }) null else list.toMutableList().apply { add(index.coerceIn(0, size), template) }
        }

    private fun write(change: (List<Template>) -> List<Template>?): Boolean {
        if (failWrites) return false
        val next = change(state.value) ?: return false
        state.value = next
        return true
    }
}
