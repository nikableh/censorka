package moe.nikableh.censorka.data.image

import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

/** Keeps photos by name. [write] stands in for the camera app, and the photo then reads through [importer]. */
class FakePhotoCaptures(
    private val importer: FakeSourceImporter = FakeSourceImporter(),
) : PhotoCaptures {
    val photos = mutableSetOf<String>()
    var failNewPhotos = false
    private var next = 1

    fun write(
        name: String,
        bytes: ByteString = "photo $name".encodeUtf8(),
    ) {
        photos += name
        importer.images[uriOf(name)] = bytes
    }

    /** The photo at a URI from [uriOf], as the camera app gets it. */
    fun writeTo(uri: String) = write(uri.removePrefix(ROOT))

    override suspend fun newPhoto(): String? = if (failNewPhotos) null else "photo-${next++}.jpg"

    override fun uriOf(name: String): String = ROOT + name

    override suspend fun isWritten(name: String): Boolean = name in photos

    override suspend fun delete(name: String) {
        photos -= name
        importer.images -= uriOf(name)
    }

    override suspend fun deleteLeftovers(keep: Set<String>) = (photos - keep).forEach { delete(it) }

    private companion object {
        const val ROOT = "content://captures/"
    }
}
