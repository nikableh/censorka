package moe.nikableh.censorka.domain.metadata

private class IptcField(
    val record: Int,
    val id: Int,
    val start: Int,
    val end: Int,
)

/** The IPTC records inside Photoshop's image resources, which also hold a thumbnail of their own. */
internal fun iptcOfPhotoshop(resources: ByteArray): ByteArray? {
    var at = 0
    while (at + 12 <= resources.size) {
        if (resources.decodeToString(at, at + 4) != "8BIM") return null
        val id = resources.be16(at + 4)
        // A name with its length in front, padded to an even count
        val nameSize = (resources[at + 6].toInt() and 0xFF) + 1
        val sizeAt = at + 6 + nameSize + nameSize % 2
        if (sizeAt + 4 > resources.size) return null
        val size = resources.be32(sizeAt)
        val data = sizeAt + 4
        if (size < 0 || size > resources.size - data) return null
        if (id == IPTC_RESOURCE) return resources.copyOfRange(data, data + size)
        at = data + size + size % 2
    }
    return null
}

/** The fields of [records] without the preview image a field can hold. Null when none is left. */
internal fun cleanIptc(records: ByteArray): ByteArray? =
    fields(records)
        .filter { it.record in 1..2 && !(it.record == 2 && it.id in PREVIEW_FIELDS) && !records.holdsJpeg(it.start, it.end) }
        .fold(ByteArray(0)) { kept, field -> kept + records.copyOfRange(field.start, field.end) }
        .takeIf { it.isNotEmpty() }

internal fun iptcKinds(records: ByteArray): Set<MetadataKind> =
    fields(records)
        .filter { it.record == 2 && it.id != VERSION_FIELD && it.end - it.start > FIELD_HEADER }
        .map {
            when (it.id) {
                26, 27, 90, 92, 95, 100, 101 -> MetadataKind.Location
                55, 60, 62, 63 -> MetadataKind.Dates
                5, 25, 40, 80, 85, 105, 110, 115, 116, 118, 120, 122 -> MetadataKind.Author
                else -> MetadataKind.Other
            }
        }.toSet()

private fun fields(records: ByteArray): List<IptcField> =
    buildList {
        var at = 0
        while (at + FIELD_HEADER <= records.size && records[at] == FIELD_MARK) {
            val size = records.be16(at + 3)
            // The top bit marks a field over 32 KB, which holds no text
            val end = at + FIELD_HEADER + size
            if (size >= 0x8000 || end > records.size) return@buildList
            add(IptcField(records[at + 1].toInt(), records[at + 2].toInt() and 0xFF, at, end))
            at = end
        }
    }

private const val IPTC_RESOURCE = 0x0404
private const val FIELD_MARK: Byte = 0x1C
private const val FIELD_HEADER = 5
private const val VERSION_FIELD = 0
private val PREVIEW_FIELDS = 200..202
