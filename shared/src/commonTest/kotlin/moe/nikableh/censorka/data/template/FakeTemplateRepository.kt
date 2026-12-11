package moe.nikableh.censorka.data.template

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import moe.nikableh.censorka.domain.template.Template

class FakeTemplateRepository(
    initial: List<Template> = emptyList(),
) : TemplateRepository {
    val state = MutableStateFlow(initial)
    var failWrites = false

    override val templates: Flow<List<Template>> = state

    override suspend fun add(template: Template): Boolean = write { it + template }

    override suspend fun rename(
        id: String,
        name: String,
    ): Boolean = write { list -> list.map { if (it.id == id) it.copy(name = name) else it } }

    override suspend fun delete(id: String): Boolean = write { list -> list.filterNot { it.id == id } }

    override suspend fun restore(
        template: Template,
        index: Int,
    ): Boolean = write { it.toMutableList().apply { add(index.coerceIn(0, size), template) } }

    private fun write(change: (List<Template>) -> List<Template>): Boolean {
        if (failWrites) return false
        state.update(change)
        return true
    }
}
