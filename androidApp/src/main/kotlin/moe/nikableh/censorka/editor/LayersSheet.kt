package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerRef
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.document.styles
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.render.StrokeGeometry
import moe.nikableh.censorka.render.geometry
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.ClipboardImageEffect
import moe.nikableh.censorka.ui.EndWrapRow
import moe.nikableh.censorka.ui.ExpandIcon
import moe.nikableh.censorka.ui.editor.AddImageState
import moe.nikableh.censorka.ui.editor.LayerRow
import moe.nikableh.censorka.ui.editor.LayersPanelState
import moe.nikableh.censorka.ui.text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Frame 11: every layer top first, then the original image. A row tap makes the layer current, and the current row
 * has a ring. A long press, or Select in frame 20's menu, checks the row for Delete, and while any row is checked a
 * tap checks or unchecks. With none checked Merge down and Delete take the current layer. The handle drags a row to a new place and
 * More opens the menu. New layer in the header opens a menu too. It adds an image, or an empty layer above the current
 * one, which shows as a row of its own until a stroke goes into it. [layerPictures] are small copies of the images that are
 * layers. [snackbar] shows in the sheet, so a message shows while the sheet stays open.
 */
@Composable
fun LayersSheet(
    panel: LayersPanelState,
    document: Document,
    original: ImageBitmap?,
    actions: LayerActions,
    newLayer: Availability,
    addImage: AddImageState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    layerPictures: Map<LayerId, ImageBitmap> = emptyMap(),
    snackbar: SnackbarHostState? = null,
    inPanel: Boolean = false,
) {
    EditorBottomSheet(onDismiss = onDismiss, modifier = modifier, snackbar = snackbar, inPanel = inPanel, closable = false) {
        LayersHeader(newLayer, addImage, actions)
        val gap = with(LocalDensity.current) { Spacing.s4.toPx() }
        val fallbackHeight = with(LocalDensity.current) { Sizes.row.toPx() }
        // A wrapped subtitle makes a row taller than 56 dp, so the drop target walks the measured heights
        val heights = remember { mutableStateMapOf<LayerId, Int>() }
        var dragging by remember { mutableStateOf<Int?>(null) }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val rows = panel.rows
        val checking = panel.checked.isNotEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s4)) {
            val rowHeights = rows.map { heights[it.layer.id]?.toFloat() ?: fallbackHeight }
            val pending = panel.pending
            // A row is given only what it shows, so a slider on one leaves the others and their thumbnails as they are
            val last = rows.lastIndex
            rows.forEachIndexed { index, row ->
                val id = row.layer.id
                if (pending?.index == index) PendingLayerRow(pending.ref)
                val from = dragging
                val target = from?.let { reorderTarget(it, dragOffset, rowHeights, gap) }
                // Rows between the dragged one and its target make room for it
                val room = from?.let { rowHeights[it] + gap } ?: 0f
                val shift =
                    when {
                        from == null || target == null || index == from -> 0f
                        index in (from + 1)..target -> -room
                        index in target until from -> room
                        else -> 0f
                    }
                LayerPanelRow(
                    row = row,
                    checked = id in panel.checked,
                    checking = checking,
                    imageSize = document.imageSize,
                    transform = document.transform,
                    original = original,
                    picture = layerPictures[id],
                    actions = actions,
                    onDragStart = {
                        dragging = index
                        dragOffset = 0f
                    },
                    onDrag = { dragOffset += it },
                    onDragEnd = {
                        val to = target ?: index
                        dragging = null
                        dragOffset = 0f
                        if (to != index) actions.onReorder(id, last - to)
                    },
                    onDragCancel = {
                        dragging = null
                        dragOffset = 0f
                    },
                    modifier =
                        Modifier
                            .onSizeChanged { heights[id] = it.height }
                            .zIndex(if (index == dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (index == dragging) dragOffset else shift },
                )
            }
            if (pending != null && pending.index >= rows.size) PendingLayerRow(pending.ref)
            OriginalImageRow(document.imageSize, document.transform, original)
        }
        // Shown with nothing checked too, so checking the first row moves no rows
        LayersBar(panel.checked.size, panel, actions)
    }
}

@Composable
private fun LayersHeader(
    newLayer: Availability,
    addImage: AddImageState,
    actions: LayerActions,
) {
    EndWrapRow(
        gap = Spacing.s12,
        lineGap = Spacing.s8,
        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.s12),
        lead = { SheetTitle(stringResource(R.string.layers_title)) },
        trail = {
            var menuOpen by remember { mutableStateOf(false) }
            ClipboardImageEffect(actions.onClipboardChange)
            val state = stringResource(if (menuOpen) R.string.state_expanded else R.string.state_collapsed)
            Box {
                Button(
                    onClick = { menuOpen = true },
                    modifier = Modifier.heightIn(min = Sizes.control).semantics { stateDescription = state },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    contentPadding = PaddingValues(start = Spacing.s16, end = Spacing.s12),
                ) {
                    Text(
                        text = stringResource(R.string.editor_new_layer),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(end = Spacing.s8),
                    )
                    ExpandIcon(menuOpen)
                }
                NewLayerMenu(menuOpen, newLayer, addImage, actions, onDismiss = { menuOpen = false })
            }
        },
    )
}

/** An empty layer to draw on, or an image from the photo picker or the clipboard. */
@Composable
private fun NewLayerMenu(
    expanded: Boolean,
    newLayer: Availability,
    addImage: AddImageState,
    actions: LayerActions,
    onDismiss: () -> Unit,
) {
    EditorMenu(expanded = expanded, onDismiss = onDismiss) {
        // The menu is a window of its own, which gets the focus back when the user returns from copying an image
        ClipboardImageEffect(actions.onClipboardChange)
        MenuItem(R.drawable.ic_edit, stringResource(R.string.editor_empty_layer), newLayer) {
            onDismiss()
            actions.onEmptyLayerClick()
        }
        MenuItem(R.drawable.ic_add_photo_alternate, stringResource(R.string.start_open_image), addImage.open) {
            onDismiss()
            actions.onOpenImageClick()
        }
        MenuItem(R.drawable.ic_content_paste, stringResource(R.string.start_paste_image), addImage.paste) {
            onDismiss()
            actions.onPasteImageClick()
        }
    }
}

/** The ring on the current layer's row, in the primary colour. */
@Composable
private fun Modifier.currentRing(): Modifier = border(Strokes.regular, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large)

/**
 * The current layer while it is a new empty one, named as the stroke layer it becomes. It is no document layer yet, so
 * it has nothing to hide, lock, move or delete.
 */
@Composable
private fun PendingLayerRow(ref: LayerRef) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.row)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .currentRing()
                .semantics { selected = true }
                .padding(start = Spacing.s8, end = Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(ComponentSizes.sheetRowThumbnail)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
        )
        Column(Modifier.weight(1f).padding(horizontal = Spacing.s12, vertical = Spacing.s4)) {
            Text(
                text = ref.displayName(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.layer_empty),
                style = CensorkaTheme.extras.bodyCompact,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LayerPanelRow(
    row: LayerRow,
    checked: Boolean,
    checking: Boolean,
    imageSize: ImageSize,
    transform: ImageTransform,
    original: ImageBitmap?,
    picture: ImageBitmap?,
    actions: LayerActions,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layer = row.layer
    val name = layer.ref.displayName()
    val content = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val muted = CensorkaTheme.colors.onSurfaceMuted
    val iconTint = if (layer.hidden) muted else content
    val trailingTint = if (checked) content else MaterialTheme.colorScheme.onSurfaceVariant
    val select = stringResource(R.string.layer_select)
    Box(modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.row)
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ).then(if (row.current) Modifier.currentRing() else Modifier)
                    .combinedClickable(
                        role = if (checking) Role.Checkbox else Role.Button,
                        onLongClickLabel = select,
                        onLongClick = { actions.onCheck(layer.id) },
                        onClick = { if (checking) actions.onCheck(layer.id) else actions.onSelect(layer.id) },
                    ).semantics { selected = if (checking) checked else row.current }
                    .padding(start = Spacing.s8, end = Spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (layer.shape is LayerShape.Image) {
                ImageLayerThumbnail(picture, layer.hidden, checked)
            } else {
                LayerThumbnail(layer, imageSize, transform, original, picture, checked)
            }
            Column(Modifier.weight(1f).padding(horizontal = Spacing.s12, vertical = Spacing.s4)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (layer.hidden) muted else content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = layer.rowDetail(),
                    style = CensorkaTheme.extras.bodyCompact,
                    color =
                        if (layer.hidden) {
                            muted
                        } else if (checked) {
                            content
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    // A text can hold more words than the sheet has room for
                    maxLines = if (layer.shape is LayerShape.Text) 2 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (layer.hidden) {
                RowAction(
                    R.drawable.ic_visibility_off,
                    stringResource(R.string.layers_row_show, name),
                    { actions.onHiddenToggle(layer.id) },
                    muted,
                )
            } else {
                RowAction(
                    R.drawable.ic_visibility,
                    stringResource(R.string.layers_row_hide, name),
                    { actions.onHiddenToggle(layer.id) },
                    content,
                )
            }
            if (layer.locked) {
                val unlock = stringResource(R.string.layers_row_unlock, name)
                RowAction(R.drawable.ic_lock, unlock, { actions.onLockedToggle(layer.id) }, MaterialTheme.colorScheme.primary)
            } else {
                RowAction(
                    R.drawable.ic_lock_open,
                    stringResource(R.string.layers_row_lock, name),
                    { actions.onLockedToggle(layer.id) },
                    iconTint,
                )
            }
            val currentOnDrag by rememberUpdatedState(onDrag)
            val currentOnDragEnd by rememberUpdatedState(onDragEnd)
            val currentOnDragStart by rememberUpdatedState(onDragStart)
            val currentOnDragCancel by rememberUpdatedState(onDragCancel)
            val reorder = stringResource(R.string.layers_row_reorder, name)
            Box(
                modifier =
                    Modifier
                        .size(width = Sizes.touchTarget, height = Sizes.row)
                        .pointerInput(layer.id) {
                            detectDragGestures(
                                onDragStart = { currentOnDragStart() },
                                onDragEnd = { currentOnDragEnd() },
                                onDragCancel = { currentOnDragCancel() },
                                onDrag = { change, amount ->
                                    change.consume()
                                    currentOnDrag(amount.y)
                                },
                            )
                        }.semantics { contentDescription = reorder },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_reorder),
                    contentDescription = null,
                    tint = trailingTint,
                    modifier = Modifier.size(IconSizes.medium),
                )
            }
            var menuOpen by remember { mutableStateOf(false) }
            val more = stringResource(R.string.layers_row_more, name)
            Box {
                Box(
                    modifier =
                        Modifier
                            .size(Sizes.touchTarget)
                            .clip(CircleShape)
                            // The open menu's row keeps its More button pressed, the content colour at the pressed state layer's 10%
                            .background(if (menuOpen) content.copy(alpha = PRESSED_LAYER) else Color.Transparent)
                            .clickable(role = Role.Button, onClick = { menuOpen = true })
                            .semantics { contentDescription = more },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_more_vert),
                        contentDescription = null,
                        tint = trailingTint,
                        modifier = Modifier.size(IconSizes.medium),
                    )
                }
                LayerMenu(expanded = menuOpen, row = row, checked = checked, actions = actions, onDismiss = { menuOpen = false })
            }
        }
    }
}

/** A round 48 dp icon button inside a row, the same shape as the row's More button. */
@Composable
private fun RowAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color,
) {
    Box(
        modifier =
            Modifier
                .size(Sizes.touchTarget)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(IconSizes.medium))
    }
}

/**
 * `components.sheetRow`'s 40 dp thumbnail: the layer alone in its colour over the original image around its box. Frame
 * 11 draws a plain paper tile, which tells two lines apart only by angle. [picture] holds the letters of a text, upright,
 * and is null until they are drawn.
 */
@Composable
private fun LayerThumbnail(
    layer: Layer,
    imageSize: ImageSize,
    transform: ImageTransform,
    original: ImageBitmap?,
    picture: ImageBitmap?,
    checked: Boolean,
) {
    val soft = CensorkaTheme.colors.overlay.inkSoft
    val box = layer.shape.shownBounds(imageSize, transform)
    Canvas(Modifier.thumbnailTile(checked)) {
        if (box == null) return@Canvas
        val side = maxOf(box.width, box.height) * THUMBNAIL_MARGIN
        val centre = box.center
        val scale = size.width / side
        val outputToThumbnail =
            Matrix().apply {
                scale(scale, scale)
                translate(side / 2 - centre.x, side / 2 - centre.y)
            }
        val alpha = if (layer.hidden) HIDDEN_ALPHA else 1f
        if (original != null) {
            drawOutputImage(original, outputSize(imageSize, transform), outputToThumbnail, FilterQuality.Low)
        }
        val sourceToThumbnail =
            affine { x, y ->
                val output = sourceToOutput(Point(x, y), imageSize, transform)
                outputToThumbnail.map(Offset(output.x, output.y))
            }

        fun inkOf(style: RedactionStyle): Color = style.thumbnailColour(soft).let { it.copy(alpha = it.alpha * alpha) }

        fun drawPaths(paths: List<StrokePath>) {
            for (stroke in paths) {
                val ink = stroke.style?.let(::inkOf)
                for (piece in listOf(stroke).geometry()) {
                    val look =
                        if (piece is StrokeGeometry.Line) {
                            Stroke(
                                piece.width,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            )
                        } else {
                            Fill
                        }
                    withTransform({ transform(sourceToThumbnail) }) {
                        drawPath(
                            piece.path.asComposePath(),
                            ink ?: Color.Black,
                            style = look,
                            blendMode = if (ink == null) BlendMode.Clear else BlendMode.SrcOver,
                        )
                    }
                }
            }
        }

        fun drawText(
            text: LayerShape.Text,
            letters: ImageBitmap,
        ) {
            val reach = text.reach
            val angle = reach.rotationDegrees * PI.toFloat() / 180
            val lettersToThumbnail =
                affine { x, y ->
                    val across = (x / letters.width - 0.5f) * reach.width
                    val down = (y / letters.height - 0.5f) * if (text.flipped) -reach.height else reach.height
                    sourceToThumbnail.map(
                        Offset(
                            reach.center.x + across * cos(angle) - down * sin(angle),
                            reach.center.y + across * sin(angle) + down * cos(angle),
                        ),
                    )
                }
            withTransform({ transform(lettersToThumbnail) }) { drawImage(letters, alpha = alpha) }
        }
        for (part in layer.shape.sections) {
            erasable(part.hasErases) {
                when (val shape = part.shape) {
                    is LayerShape.Stroke -> drawPaths(shape.paths)
                    is LayerShape.Image -> Unit
                    is LayerShape.Text -> picture?.let { drawText(shape, it) }
                    is LayerShape.Region -> drawPath(regionPath(shape.parts).also { it.transform(sourceToThumbnail) }, inkOf(shape.style))
                }
                drawPaths(part.erases)
            }
        }
    }
}

/** The whole of an added image, wherever the layer lies. [image] is null until it is decoded. */
@Composable
private fun ImageLayerThumbnail(
    image: ImageBitmap?,
    hidden: Boolean,
    checked: Boolean,
) {
    val tile = Modifier.thumbnailTile(checked)
    if (image == null) {
        Box(tile)
    } else {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = tile,
            contentScale = ContentScale.Fit,
            alpha = if (hidden) HIDDEN_ALPHA else 1f,
        )
    }
}

@Composable
private fun Modifier.thumbnailTile(checked: Boolean): Modifier {
    val shape = MaterialTheme.shapes.medium
    val ring =
        if (checked) {
            BorderStroke(Strokes.regular, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outline)
        }
    return size(ComponentSizes.sheetRowThumbnail)
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .border(ring, shape)
}

/** [draw] in a layer of its own while it [erases], so that takes away only what [draw] drew. */
private fun DrawScope.erasable(
    erases: Boolean,
    draw: DrawScope.() -> Unit,
) {
    if (erases) drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), Paint()) { draw() } else draw()
}

/** The affine matrix that does what [map] does to the origin and the two unit points. */
private fun affine(map: (Float, Float) -> Offset): Matrix {
    val origin = map(0f, 0f)
    val unitX = map(1f, 0f) - origin
    val unitY = map(0f, 1f) - origin
    return Matrix().apply {
        values[Matrix.ScaleX] = unitX.x
        values[Matrix.SkewY] = unitX.y
        values[Matrix.SkewX] = unitY.x
        values[Matrix.ScaleY] = unitY.y
        values[Matrix.TranslateX] = origin.x
        values[Matrix.TranslateY] = origin.y
    }
}

private fun RedactionStyle.thumbnailColour(soft: Color): Color = if (this is RedactionStyle.Solid) Color(OPAQUE or rgb) else soft

@Composable
private fun OriginalImageRow(
    imageSize: ImageSize,
    transform: ImageTransform,
    original: ImageBitmap?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(Sizes.row)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = Spacing.s8, end = Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(
            Modifier
                .size(ComponentSizes.sheetRowThumbnail)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
        ) {
            if (original == null) return@Canvas
            val output = outputSize(imageSize, transform)
            val scale = maxOf(size.width / output.width, size.height / output.height)
            val outputToThumbnail =
                Matrix().apply {
                    scale(scale, scale)
                    translate(size.width / (2 * scale) - output.width / 2f, size.height / (2 * scale) - output.height / 2f)
                }
            drawOutputImage(original, output, outputToThumbnail, FilterQuality.Low)
        }
        Column(Modifier.weight(1f).padding(horizontal = Spacing.s12)) {
            Text(text = stringResource(R.string.layers_original), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                text = stringResource(R.string.layers_bottom),
                style = CensorkaTheme.extras.bodyCompact,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        val label = stringResource(R.string.layers_always_locked)
        Box(
            Modifier.size(width = Sizes.touchTarget, height = Sizes.row).semantics {
                contentDescription = label
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
    }
}

/**
 * With no row [checked], Merge down and Delete for the current layer. Otherwise the count of the checked rows and Delete
 * for them. Delete keeps its place, and the bar its height.
 */
@Composable
private fun LayersBar(
    checked: Int,
    panel: LayersPanelState,
    actions: LayerActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.s16),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked > 0) {
            Text(
                text = pluralStringResource(R.plurals.layers_selected, checked, checked),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
        } else {
            BarButton(
                icon = R.drawable.ic_merge_down,
                text = stringResource(R.string.layers_merge_down),
                available = panel.merge,
                colour = MaterialTheme.colorScheme.primary,
                onClick = actions.onMergeDownClick,
            )
        }
        BarButton(
            icon = R.drawable.ic_delete,
            text = stringResource(R.string.layers_delete),
            available = panel.delete,
            colour = MaterialTheme.colorScheme.error,
            onClick = actions.onPanelDeleteClick,
        )
    }
}

@Composable
private fun BarButton(
    @DrawableRes icon: Int,
    text: String,
    available: Availability,
    colour: Color,
    onClick: () -> Unit,
) {
    val reason = (available as? Availability.Unavailable)?.reason?.text()
    ReasonTooltip(reason) { showReason ->
        val shown = if (reason == null) colour else CensorkaTheme.colors.onSurfaceDisabled
        OutlinedButton(
            onClick = if (reason == null) onClick else showReason,
            modifier = Modifier.height(Sizes.controlLarge).semantics { if (reason != null) stateDescription = reason },
            border = BorderStroke(Strokes.hairline, shown),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = shown),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLargeEmphasized,
                modifier = Modifier.padding(start = Spacing.s8),
            )
        }
    }
}

/** Frame 20: preview opacity on top, then Locate, Select, Rename, Duplicate and Delete. */
@Composable
private fun LayerMenu(
    expanded: Boolean,
    row: LayerRow,
    checked: Boolean,
    actions: LayerActions,
    onDismiss: () -> Unit,
) {
    val layer = row.layer
    EditorMenu(expanded = expanded, onDismiss = onDismiss, width = ComponentSizes.menuWidthWithSlider) {
        OpacitySlider(
            opacity = layer.previewOpacity,
            label = stringResource(R.string.preview_opacity_of, layer.ref.displayName()),
            onChange = { actions.onOpacityChange(layer.id, it) },
            onRelease = { actions.onOpacityRelease(layer.id) },
            modifier = Modifier.padding(horizontal = Spacing.s12, vertical = Spacing.s8),
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.s8, vertical = Spacing.s4),
            color = MaterialTheme.colorScheme.outline,
        )
        MenuItem(R.drawable.ic_locate, stringResource(R.string.layer_locate)) {
            onDismiss()
            actions.onLocateClick(layer.id)
        }
        MenuItem(R.drawable.ic_check, stringResource(R.string.layer_select)) {
            onDismiss()
            if (!checked) actions.onCheck(layer.id)
        }
        MenuItem(R.drawable.ic_edit, stringResource(R.string.layer_rename)) {
            onDismiss()
            actions.onRenameClick(layer.id)
        }
        MenuItem(R.drawable.ic_duplicate, stringResource(R.string.layer_duplicate)) {
            onDismiss()
            actions.onDuplicateClick(layer.id)
        }
        MenuItem(R.drawable.ic_delete, stringResource(R.string.layers_delete), row.delete, danger = true) {
            onDismiss()
            actions.onDeleteClick(layer.id)
        }
    }
}

@Composable
private fun MenuItem(
    @DrawableRes icon: Int,
    text: String,
    availability: Availability = Availability.Available,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val reason = (availability as? Availability.Unavailable)?.reason?.text()
    val colour =
        when {
            reason != null -> CensorkaTheme.colors.onSurfaceDisabled
            danger -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurface
        }
    ReasonTooltip(reason) { showReason ->
        DropdownMenuItem(
            text = { Text(text = text, style = MaterialTheme.typography.bodyLarge) },
            onClick = if (reason == null) onClick else showReason,
            modifier =
                Modifier
                    .height(Sizes.controlLarge)
                    .clip(MaterialTheme.shapes.medium)
                    .semantics {
                        role = Role.Button
                        if (reason != null) stateDescription = reason
                    },
            leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large)) },
            colors = MenuDefaults.itemColors(textColor = colour, leadingIconColor = colour),
            contentPadding = PaddingValues(horizontal = Spacing.s12),
        )
    }
}

private const val OPAQUE = 0xFF000000.toInt()
private const val HIDDEN_ALPHA = 0.4f
private const val PRESSED_LAYER = 0.1f

/** The thumbnail shows the layer's box with this much of the original around it. */
private const val THUMBNAIL_MARGIN = 1.15f

/**
 * The index a row dragged from [from] by [offset] pixels lands on: it passes a neighbour once it covers half of that
 * neighbour's height and gap. [heights] are the rows' measured heights, top first.
 */
internal fun reorderTarget(
    from: Int,
    offset: Float,
    heights: List<Float>,
    gap: Float,
): Int {
    val step = if (offset >= 0f) 1 else -1
    val distance = abs(offset)
    var target = from
    var passed = 0f
    while (target + step in heights.indices) {
        val next = heights[target + step] + gap
        if (distance < passed + next / 2f) break
        passed += next
        target += step
    }
    return target
}
