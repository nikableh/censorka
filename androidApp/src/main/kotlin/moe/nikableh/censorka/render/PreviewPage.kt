package moe.nikableh.censorka.render

import android.graphics.Bitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.render.LazySourceSampler

/**
 * The image that documents with these [corners] draw on: [bitmap] is the decoded photo, or its page once flat, and
 * [sampler] reads the same image at full resolution. The caller keeps one per open image, so smart fill medians are read
 * once, and closes it when done.
 */
class PreviewPage(
    val corners: PageCorners?,
    val bitmap: Bitmap,
    val sampler: LazySourceSampler,
) : AutoCloseable {
    /** An undo can bring back other corners, and a document must never be drawn on the wrong page. */
    fun holds(document: Document): Boolean = document.corners == corners

    override fun close() = sampler.close()
}
