package moe.nikableh.censorka.data.template

import kotlinx.coroutines.flow.Flow
import moe.nikableh.censorka.domain.template.Template

interface TemplateRepository {
    /** Emits an empty list when the file cannot be read. */
    val templates: Flow<List<Template>>

    /** Each write returns false when the file could not be written. */
    suspend fun add(template: Template): Boolean

    suspend fun rename(
        id: String,
        name: String,
    ): Boolean

    suspend fun delete(id: String): Boolean

    /** Puts a deleted template back at [index], for the Undo on the delete snackbar. */
    suspend fun restore(
        template: Template,
        index: Int,
    ): Boolean
}
