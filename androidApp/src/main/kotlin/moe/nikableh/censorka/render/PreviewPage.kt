package moe.nikableh.censorka.render

import android.graphics.Bitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.render.LazySourceSampler
import java.lang.ref.WeakReference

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
    // Weak, so it is held no longer than a preview shows it. Such a bitmap can take 50 MB
    @Volatile
    private var framed: Framed? = null

    /** [bitmap] in the output frame of [document]. Most edits leave the frame alone, so the one on screen is used again. */
    fun original(document: Document): Bitmap {
        val transform = document.transform
        if (transform.isIdentity) return bitmap
        framed
            ?.takeIf { it.transform == transform }
            ?.bitmap
            ?.get()
            ?.let { return it }
        return bitmap.toOutputFrame(document.imageSize, transform).also { framed = Framed(transform, WeakReference(it)) }
    }

    /** An undo can bring back other corners, and a document must never be drawn on the wrong page. */
    fun holds(document: Document): Boolean = document.corners == corners

    override fun close() = sampler.close()

    private class Framed(
        val transform: ImageTransform,
        val bitmap: WeakReference<Bitmap>,
    )
}
