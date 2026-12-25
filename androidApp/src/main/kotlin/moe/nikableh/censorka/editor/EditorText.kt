package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectLabel
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.PaletteColour
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.SelectionShape
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.label
import moe.nikableh.censorka.domain.document.styles
import moe.nikableh.censorka.domain.history.HistoryDirection
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.history.HistoryMove
import moe.nikableh.censorka.ui.editor.EditorLoadFailure
import moe.nikableh.censorka.ui.editor.HistoryRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** "Stroke 3", or the name the user gave it. */
@Composable
fun LayerRef.displayName(): String =
    name ?: when (kind) {
        LayerKind.Stroke -> stringResource(R.string.layer_stroke, number)
        LayerKind.Region -> stringResource(R.string.layer_region, number)
        LayerKind.Image -> stringResource(R.string.layer_image, number)
        LayerKind.Text -> stringResource(R.string.layer_text, number)
    }

@Composable
fun StyleKind.text(): String =
    stringResource(
        when (this) {
            StyleKind.Solid -> R.string.style_solid
            StyleKind.Blur -> R.string.style_blur
            StyleKind.Pixelate -> R.string.style_pixelate
            StyleKind.SmartFill -> R.string.style_smart_fill
        },
    )

/** "solid, black" for a solid style, the style name for the others. Lower case, for use inside a detail line. */
@Composable
fun RedactionStyle.text(): String =
    when (this) {
        is RedactionStyle.Solid -> listOf(kind.text(), colourName(rgb)).joinToString(", ")
        else -> kind.text()
    }

@Composable
private fun colourName(rgb: Int): String =
    when (rgb and 0xFFFFFF) {
        0x000000 -> stringResource(R.string.colour_black)
        0xFFFFFF -> stringResource(R.string.colour_white)
        PaletteColour.Grey.rgb -> stringResource(R.string.colour_grey)
        else -> stringResource(R.string.colour_hex, rgb and 0xFFFFFF)
    }

/** With [square], "square" or "circle" instead of "rectangle" or "ellipse". */
@Composable
fun SelectionShape.text(square: Boolean = false): String =
    stringResource(
        when (this) {
            SelectionShape.Rectangle -> if (square) R.string.shape_square else R.string.shape_rectangle
            SelectionShape.Ellipse -> if (square) R.string.shape_circle else R.string.shape_ellipse
            SelectionShape.Lasso -> R.string.shape_lasso
            SelectionShape.Polygon -> R.string.shape_polygon
        },
    )

/**
 * "Solid, black, 24 px" for a stroke, "Solid, blur, 24 px" for strokes in several styles, "Rectangle, solid" for a
 * region with no colour, as frame 31 draws them. "1200 × 800" for an added image, whatever it is scaled to.
 */
@Composable
fun Layer.detail(): String =
    when (val shape = shape) {
        is LayerShape.Stroke -> {
            listOfNotNull(shape.styles.singleOrNull()?.text() ?: shape.kindsText(), shape.widthText())
        }

        is LayerShape.Region -> {
            listOf(shape.firstShape.text(shape.firstSquare), shape.style.kind.text())
        }

        is LayerShape.Image -> {
            listOf(shape.sizeText())
        }

        is LayerShape.Text -> {
            return shape.oneLine()
        }
    }.joinToString(", ").capitalized()

/**
 * The short subtitle of frames 10 and 11: hidden or a preview opacity first, since those explain what the user sees,
 * then a stroke's count of strokes and width, a region's style kind, an added image's size, or a text's words.
 */
@Composable
fun Layer.rowDetail(): String =
    when {
        hidden -> {
            stringResource(R.string.layer_hidden)
        }

        previewOpacity < 1f -> {
            stringResource(R.string.layer_opacity_in_editor, (previewOpacity * PERCENT).roundToInt())
        }

        else -> {
            when (val shape = shape) {
                is LayerShape.Stroke -> {
                    val count = shape.strokeCount
                    listOfNotNull(pluralStringResource(R.plurals.layer_strokes, count, count), shape.widthText()).joinToString(", ")
                }

                is LayerShape.Region, is LayerShape.Image -> {
                    styleDetail()
                }

                is LayerShape.Text -> {
                    shape.oneLine()
                }
            }
        }
    }

/** The widest stroke's width, or null when the layer holds a merged area, which has none. */
@Composable
private fun LayerShape.Stroke.widthText(): String? = if (holdsArea) null else stringResource(R.string.editor_pixels, widest.roundToInt())

/** Each style kind the strokes use once, in the order they were first drawn. */
@Composable
private fun LayerShape.Stroke.kindsText(): String =
    styles
        .map { it.kind }
        .distinct()
        .map { it.text() }
        .joinToString(", ")

/** The style kinds and a stroke's width, an added image's size or a text's, as frame 10's name pill shows them under the name. */
@Composable
fun Layer.styleDetail(): String =
    when (val shape = shape) {
        is LayerShape.Stroke -> {
            listOfNotNull(shape.kindsText(), shape.widthText())
        }

        is LayerShape.Region -> {
            listOf(shape.style.kind.text())
        }

        is LayerShape.Image -> {
            listOf(shape.sizeText())
        }

        is LayerShape.Text -> {
            listOf(stringResource(R.string.editor_pixels, shape.size.roundToInt()))
        }
    }.joinToString(", ").capitalized()

private fun LayerShape.Text.oneLine(): String = words.trim().replace('\n', ' ')

/** The pixels the added file has. */
@Composable
private fun LayerShape.Image.sizeText(): String = stringResource(R.string.size_in_pixels, size.width, size.height)

@Composable
private fun ImageTransform.detail(flattened: Boolean): String {
    val parts = mutableListOf<String>()
    if (flattened) parts += stringResource(R.string.history_corners)
    if (crop != null) parts += aspect.label(crop).text()
    if (quarterTurns.mod(4) != 0) parts += stringResource(R.string.history_turned)
    if (flipHorizontal || flipVertical) parts += stringResource(R.string.history_flipped)
    if (straightenDegrees != 0f) {
        val degrees = abs(straightenDegrees)
        val locale = LocalConfiguration.current.locales[0]
        val whole = degrees.roundToInt()
        val shown = if (degrees == whole.toFloat()) "$whole" else String.format(locale, "%.1f", degrees)
        parts += stringResource(R.string.history_straightened, shown)
    }
    return parts.joinToString(", ").capitalized()
}

/** A ratio as history names it, "3:4, straightened 2°". The crop chips share the ratios' text. */
@Composable
fun AspectLabel.text(): String =
    when (this) {
        AspectLabel.Free -> stringResource(R.string.aspect_free)
        AspectLabel.Original -> stringResource(R.string.aspect_original)
        AspectLabel.Square -> stringResource(R.string.aspect_square)
        AspectLabel.FourThree -> stringResource(R.string.aspect_four_three)
        AspectLabel.ThreeFour -> stringResource(R.string.aspect_three_four)
        AspectLabel.SixteenNine -> stringResource(R.string.aspect_sixteen_nine)
        AspectLabel.NineSixteen -> stringResource(R.string.aspect_nine_sixteen)
    }

/** The two lines of a history row. */
data class HistoryRowText(
    val title: String,
    val detail: String,
)

@Composable
fun HistoryRow.text(): HistoryRowText = HistoryRowText(title = label.title(), detail = detail())

/** What a step is called in the history list and in the toast of an undo or redo. */
@Composable
fun HistoryLabel.title(): String =
    when (this) {
        HistoryLabel.Opened -> ""
        is HistoryLabel.AddStroke -> layer.displayName()
        is HistoryLabel.AddToStroke -> stringResource(R.string.history_add_to_stroke, layer.displayName())
        is HistoryLabel.Erase -> stringResource(R.string.history_erase, layer.displayName())
        is HistoryLabel.AddRegion -> layer.displayName()
        is HistoryLabel.AddImage -> layer.displayName()
        is HistoryLabel.AddText -> layer.displayName()
        is HistoryLabel.EditText -> stringResource(R.string.history_edit_text, layer.displayName())
        is HistoryLabel.DeleteLayers -> layers.title(R.string.history_delete, R.plurals.history_delete_many)
        is HistoryLabel.Duplicate -> stringResource(R.string.history_duplicate, source.displayName())
        is HistoryLabel.MergeDown -> stringResource(R.string.history_merge_down, upper.displayName())
        is HistoryLabel.Rename -> stringResource(R.string.history_rename, layer.displayName())
        is HistoryLabel.SetHidden if hidden -> layers.title(R.string.history_hide, R.plurals.history_hide_many)
        is HistoryLabel.SetHidden -> layers.title(R.string.history_show, R.plurals.history_show_many)
        is HistoryLabel.SetLocked -> stringResource(if (locked) R.string.history_lock else R.string.history_unlock, layer.displayName())
        is HistoryLabel.Reorder -> stringResource(R.string.history_reorder, layer.displayName())
        is HistoryLabel.Move -> layers.title(R.string.history_move, R.plurals.history_move_many)
        is HistoryLabel.Resize -> stringResource(R.string.history_resize, layer.displayName())
        is HistoryLabel.Rotate -> stringResource(R.string.history_rotate, layer.displayName())
        is HistoryLabel.Transform -> stringResource(R.string.history_transform, layer.displayName())
        is HistoryLabel.Reshape -> stringResource(R.string.history_reshape, layer.displayName())
        is HistoryLabel.ChangeStyle -> stringResource(R.string.history_style, layer.displayName())
        is HistoryLabel.PreviewOpacity -> stringResource(R.string.history_opacity, layer.displayName())
        HistoryLabel.Crop -> stringResource(R.string.history_crop)
        is HistoryLabel.ShowHiddenLayers -> stringResource(R.string.history_show_hidden)
    }

/** One layer by its name, several by their count. */
@Composable
private fun List<LayerRef>.title(
    @StringRes one: Int,
    @PluralsRes many: Int,
): String = singleOrNull()?.let { stringResource(one, it.displayName()) } ?: pluralStringResource(many, size, size)

@Composable
private fun HistoryRow.detail(): String =
    when (val label = label) {
        HistoryLabel.Opened -> {
            ""
        }

        is HistoryLabel.DeleteLayers -> {
            val count = label.layers.size
            if (count == 1) {
                stringResource(R.string.history_layer_removed)
            } else {
                pluralStringResource(R.plurals.history_layers_removed, count, count)
            }
        }

        is HistoryLabel.Rename -> {
            label.newName ?: stringResource(R.string.history_default_name)
        }

        is HistoryLabel.PreviewOpacity -> {
            stringResource(R.string.history_opacity_value, (label.opacity * 100).roundToInt())
        }

        HistoryLabel.Crop -> {
            transform.detail(flattened)
        }

        is HistoryLabel.ShowHiddenLayers -> {
            pluralStringResource(R.plurals.history_layers_shown, label.layerCount, label.layerCount)
        }

        else -> {
            layer?.detail().orEmpty()
        }
    }

/** The toast of an undo or redo, "Undone: Delete Stroke 2". */
@Composable
fun HistoryMove.text(): String =
    stringResource(
        when (direction) {
            HistoryDirection.Undo -> R.string.history_undid
            HistoryDirection.Redo -> R.string.history_redid
        },
        label.title(),
    )

/** The icon frame 31 draws in front of each kind of step. */
@DrawableRes
fun HistoryLabel.icon(): Int =
    when (this) {
        is HistoryLabel.AddStroke, is HistoryLabel.AddToStroke -> {
            R.drawable.ic_brush
        }

        is HistoryLabel.Erase -> {
            R.drawable.ic_eraser
        }

        is HistoryLabel.AddRegion, is HistoryLabel.Move, is HistoryLabel.Resize, is HistoryLabel.Reshape -> {
            R.drawable.ic_select
        }

        is HistoryLabel.AddImage -> {
            R.drawable.ic_image
        }

        is HistoryLabel.AddText, is HistoryLabel.EditText -> {
            R.drawable.ic_text
        }

        is HistoryLabel.Rotate -> {
            R.drawable.ic_rotate
        }

        is HistoryLabel.Transform -> {
            R.drawable.ic_transform
        }

        is HistoryLabel.DeleteLayers -> {
            R.drawable.ic_delete
        }

        is HistoryLabel.MergeDown -> {
            R.drawable.ic_merge_down
        }

        is HistoryLabel.ChangeStyle, is HistoryLabel.PreviewOpacity -> {
            R.drawable.ic_drop
        }

        is HistoryLabel.SetHidden, is HistoryLabel.ShowHiddenLayers -> {
            R.drawable.ic_visibility
        }

        HistoryLabel.Crop -> {
            R.drawable.ic_crop
        }

        HistoryLabel.Opened, is HistoryLabel.Duplicate, is HistoryLabel.Rename, is HistoryLabel.SetLocked, is HistoryLabel.Reorder -> {
            R.drawable.ic_layers
        }
    }

@Composable
fun EditorLoadFailure.text(): String =
    stringResource(
        when (this) {
            EditorLoadFailure.DraftNotFound -> R.string.editor_failed_not_found
            EditorLoadFailure.DraftDamaged -> R.string.editor_failed_damaged
            EditorLoadFailure.ImageUnreadable -> R.string.editor_failed_unreadable
        },
    )

/** A shape's name on its own, as frame 8's chosen shape button shows it. */
@Composable
fun SelectionShape.label(square: Boolean = false): String = text(square).capitalized()

private const val PERCENT = 100

internal fun String.capitalized(): String = replaceFirstChar { it.titlecase(Locale.getDefault()) }
