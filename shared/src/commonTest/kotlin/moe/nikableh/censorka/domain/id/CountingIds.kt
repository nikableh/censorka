package moe.nikableh.censorka.domain.id

/** Ids "id1", "id2" and so on, in the order they are asked for. */
class CountingIds : IdGenerator {
    private var next = 1

    override fun newId(): String = "id${next++}"
}
