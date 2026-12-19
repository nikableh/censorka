package moe.nikableh.censorka.domain.id

import dev.zacsweers.metro.Inject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** New ids for stored things, such as export files. Tests pass a predictable one. */
fun interface IdGenerator {
    fun newId(): String
}

@Inject
class RandomIdGenerator : IdGenerator {
    @OptIn(ExperimentalUuidApi::class)
    override fun newId(): String = Uuid.random().toString()
}
