package moe.nikableh.censorka.data.image

import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ForwardingSource

/** Serves the URIs in [images] and fails every other one. */
class FakeSourceImporter(
    val images: MutableMap<String, ByteString> = mutableMapOf(URI to "image bytes".encodeUtf8()),
) : SourceImporter {
    val opened = mutableListOf<String>()

    /** URIs whose stream was closed, once per close. */
    val closed = mutableListOf<String>()

    override suspend fun open(uri: String): ImportedSource? {
        val bytes = images[uri] ?: return null
        opened += uri
        val source =
            object : ForwardingSource(Buffer().write(bytes)) {
                override fun close() {
                    closed += uri
                    super.close()
                }
            }
        return ImportedSource(SourceInfo(mimeType = "image/png", displayName = "photo.png", uri = uri), source)
    }

    companion object {
        const val URI = "content://images/1"
    }
}

/** Every file decodes to [size], or none does when it is null. */
class FakePhotoDecoder(
    var size: ImageSize? = ImageSize(1080, 1440),
) : PhotoDecoder {
    val read = mutableListOf<String>()

    override suspend fun readSize(path: String): ImageSize? {
        read += path
        return size
    }
}
