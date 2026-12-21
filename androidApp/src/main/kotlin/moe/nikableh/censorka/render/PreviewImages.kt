package moe.nikableh.censorka.render

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.render.RedactionRenderer
import moe.nikableh.censorka.domain.render.RenderMode
import moe.nikableh.censorka.domain.render.SmartFillColours
import kotlin.math.max
import kotlin.math.roundToInt

/** The image as the user sees it with every layer hidden, and with [document]'s visible layers drawn, both in the output frame. */
class PreviewImages(
    val document: Document,
    val original: Bitmap,
    val redacted: Bitmap,
)

/**
 * Renders [document]'s visible layers over a copy of [base], the decoded source, and puts both through the image
 * transform. [base] is never written, so compare can draw it as it came from the decoder.
 */
suspend fun RedactionRenderer.renderPreview(
    document: Document,
    base: Bitmap,
    smartFill: SmartFillColours,
    compute: CoroutineDispatcher,
): PreviewImages {
    val copy = withContext(compute) { base.copy(Bitmap.Config.ARGB_8888, true) }
    render(document, copy, RenderMode.Preview, smartFill)
    return withContext(compute) {
        PreviewImages(
            document = document,
            original = base.toOutputFrame(document.imageSize, document.transform),
            redacted = copy.toOutputFrame(document.imageSize, document.transform),
        )
    }
}

/** The preview decode size: the window's longer side times 1.5, so a zoom of 1.5 still meets screen pixels. */
fun previewMaxSide(
    windowWidthPx: Int,
    windowHeightPx: Int,
): Int = (max(windowWidthPx, windowHeightPx) * PREVIEW_SCALE).roundToInt().coerceIn(1, PREVIEW_MAX_SIDE)

private const val PREVIEW_SCALE = 1.5f

// Two ARGB copies of a 4096 by 3072 preview take 100 MB, about what a phone app may hold
private const val PREVIEW_MAX_SIDE = 4096
