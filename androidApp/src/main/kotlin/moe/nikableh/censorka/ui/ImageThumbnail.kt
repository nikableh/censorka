package moe.nikableh.censorka.ui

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
 * has been decoded, or when it does not decode, a tile with an icon fills the slot.
 */
@Composable
fun ImageThumbnail(
    thumbnail: ImageBitmap?,
    modifier: Modifier = Modifier,
    size: Dp = ComponentSizes.imageThumbnail,
) {
    val shape = MaterialTheme.shapes.extraSmall
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = null,
                modifier =
                    Modifier
                        .aspectRatio(thumbnail.width.toFloat() / thumbnail.height)
                        .clip(shape)
                        .border(Strokes.hairline, MaterialTheme.colorScheme.outline, shape),
            )
            return@Box
        }
        Box(
            modifier = Modifier.fillMaxSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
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
}
