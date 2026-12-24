package moe.nikableh.censorka.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Strokes

/**
 * `components.imageThumbnail`: the whole image, never cropped, in the middle of a square slot of [size]. Until the image
 * has been decoded, or when it does not decode, a tile with an icon fills the slot. An image that comes after the slot
 * fades in as the tile fades out, and one that is there from the start shows at once.
 */
@Composable
fun ImageThumbnail(
    thumbnail: ImageBitmap?,
    modifier: Modifier = Modifier,
    size: Dp = ComponentSizes.imageThumbnail,
) {
    Crossfade(
        targetState = thumbnail,
        modifier = modifier.size(size),
        animationSpec = tween(THUMBNAIL_FADE_MILLIS, easing = LinearEasing),
        label = "thumbnail",
    ) { image ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (image != null) WholeImage(image) else EmptyTile()
        }
    }
}

@Composable
private fun WholeImage(image: ImageBitmap) {
    val shape = MaterialTheme.shapes.extraSmall
    Image(
        bitmap = image,
        contentDescription = null,
        modifier =
            Modifier
                .aspectRatio(image.width.toFloat() / image.height)
                .clip(shape)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outline, shape),
    )
}

@Composable
private fun EmptyTile() {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_image),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(IconSizes.large),
        )
    }
}

internal const val THUMBNAIL_FADE_MILLIS = 200
