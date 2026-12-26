package moe.nikableh.censorka.data.image

import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.data.draft.DraftRepository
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
        return ImportedSource(SourceInfo(mimeType = "image/png"), source)
    }

    companion object {
        const val URI = "content://images/1"
    }
}

/** Every file decodes to [size], or none does when it is null. */
class FakePhotoDecoder(
    var size: ImageSize? = ImageSize(1080, 1440),
    private val hasGainMap: Boolean = false,
) : PhotoDecoder {
    val read = mutableListOf<String>()

    /** Each read waits for this, if set. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun readSize(path: String): ImageSize? {
        read += path
        gate?.await()
        return size
    }

    override suspend fun hasGainMap(path: String): Boolean = hasGainMap
}

/** Adds the images [importer] serves to [drafts], as "image-1" and so on. */
fun fakeImageAdder(
    drafts: DraftRepository,
    importer: SourceImporter = FakeSourceImporter(),
    decoder: PhotoDecoder = FakePhotoDecoder(),
): ImageAdder {
    var ids = 0
    return ImageAdder(importer, decoder, drafts) { "image-${++ids}" }
}
