package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.template.shapeIn
import moe.nikableh.censorka.theme.ArtColors
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Elevations
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes
import moe.nikableh.censorka.ui.editor.TemplateRow
import moe.nikableh.censorka.ui.editor.TemplatesState
import moe.nikableh.censorka.ui.text
import kotlin.math.min

/** Callbacks of the template picker, its row menu and the chips of frames 22 and 23. */
data class TemplateActions(
    val onTemplatesClick: () -> Unit = {},
    val onApplyClick: (id: String) -> Unit = {},
    val onOfferDismiss: () -> Unit = {},
    val onReviewUndoClick: () -> Unit = {},
    val onReviewDoneClick: () -> Unit = {},
    val onRenameClick: (id: String) -> Unit = {},
    val onDeleteClick: (id: String) -> Unit = {},
)

/**
 * Frame 21: templates that fit the image with Apply, then those from other sizes, which cannot be applied. Each row's
 * menu is frame 41. A tap on a row that cannot be applied shows why. [snackbar] shows in the sheet, since a delete's
 * Undo shows while this sheet stays open.
 */
@Composable
fun TemplatesSheet(
    templates: TemplatesState,
    imageSize: ImageSize,
    actions: TemplateActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState? = null,
    inPanel: Boolean = false,
) {
    EditorBottomSheet(onDismiss = onDismiss, modifier = modifier, snackbar = snackbar, inPanel = inPanel) {
        SheetTitle(stringResource(R.string.templates_title))
        if (templates.fitting.isEmpty() && templates.otherSizes.isEmpty()) {
            Text(
                text = stringResource(R.string.templates_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.s14),
            )
        }
        if (templates.fitting.isNotEmpty()) {
            TemplateSection(
                title = stringResource(R.string.templates_fits, imageSize.width, imageSize.height),
                rows = templates.fitting,
                fits = true,
                actions = actions,
                modifier = Modifier.padding(top = Spacing.s14),
            )
        }
        if (templates.otherSizes.isNotEmpty()) {
            TemplateSection(
                title = stringResource(R.string.templates_other_sizes),
                rows = templates.otherSizes,
                fits = false,
                actions = actions,
                modifier = Modifier.padding(top = if (templates.fitting.isEmpty()) Spacing.s14 else Spacing.s16),
            )
        }
    }
}

@Composable
private fun TemplateSection(
    title: String,
    rows: List<TemplateRow>,
    fits: Boolean,
    actions: TemplateActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s4)) {
            rows.forEach { TemplatePickerRow(it, fits, actions) }
        }
    }
}

@Composable
private fun TemplatePickerRow(
    row: TemplateRow,
    fits: Boolean,
    actions: TemplateActions,
) {
    val reason = (row.apply as? Availability.Unavailable)?.reason?.text()
    val textColour = if (fits) MaterialTheme.colorScheme.onSurface else CensorkaTheme.colors.onSurfaceMuted
    val detailColour = if (fits) MaterialTheme.colorScheme.onSurfaceVariant else CensorkaTheme.colors.onSurfaceMuted
    val layers = pluralStringResource(R.plurals.template_layers, row.layerCount, row.layerCount)
    ReasonTooltip(reason) { showReason ->
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.bar)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(if (reason != null) Modifier.clickable(onClick = showReason) else Modifier)
                    .semantics { if (reason != null) stateDescription = reason }
                    .padding(start = Spacing.s10, end = Spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
        ) {
            TemplateThumbnail(row)
            Column(Modifier.weight(1f).padding(vertical = Spacing.s4)) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = textColour,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        if (fits) {
                            layers
                        } else {
                            stringResource(R.string.template_layers_size, layers, row.imageSize.width, row.imageSize.height)
                        },
                    style = CensorkaTheme.extras.bodyCompact,
                    color = detailColour,
                )
            }
            if (reason == null) {
                val apply = stringResource(R.string.template_apply_named, row.name)
                Button(
                    onClick = { actions.onApplyClick(row.id) },
                    modifier = Modifier.height(Sizes.control).semantics { contentDescription = apply },
                    contentPadding = PaddingValues(horizontal = Spacing.s20),
                ) {
                    Text(text = stringResource(R.string.template_apply), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
            TemplateMoreButton(row, actions)
        }
    }
}

@Composable
private fun TemplateMoreButton(
    row: TemplateRow,
    actions: TemplateActions,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val more = stringResource(R.string.layers_row_more, row.name)
    val content = MaterialTheme.colorScheme.onSurfaceVariant
    Box {
        Box(
            modifier =
                Modifier
                    .size(Sizes.control)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = { menuOpen = true })
                    .semantics { contentDescription = more },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_more_vert),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
        TemplateMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            onRenameClick = { actions.onRenameClick(row.id) },
            onDeleteClick = { actions.onDeleteClick(row.id) },
        )
    }
}

/** Frame 41: Rename, and Delete, which asks nothing and offers Undo on the snackbar. */
@Composable
private fun TemplateMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(ComponentSizes.menuWidth).padding(horizontal = Spacing.s8),
        shape = MaterialTheme.shapes.largeIncreased,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = Elevations.level4,
        border = if (CensorkaTheme.colors.isDark) null else BorderStroke(Strokes.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        TemplateMenuItem(R.drawable.ic_edit, stringResource(R.string.layer_rename), MaterialTheme.colorScheme.onSurface) {
            onDismiss()
            onRenameClick()
        }
        TemplateMenuItem(R.drawable.ic_delete, stringResource(R.string.layers_delete), MaterialTheme.colorScheme.error) {
            onDismiss()
            onDeleteClick()
        }
    }
}

@Composable
private fun TemplateMenuItem(
    @DrawableRes icon: Int,
    text: String,
    colour: Color,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        modifier =
            Modifier
                .height(Sizes.controlLarge)
                .clip(MaterialTheme.shapes.medium)
                .semantics { role = Role.Button },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.large)) },
        colors = MenuDefaults.itemColors(textColor = colour, leadingIconColor = colour),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    )
}

/**
 * Frame 21's 40 by 52 tile: paper with the template's layers where they would land on an image of its size, fitted
 * into the tile. No pixels of any image are stored, so the tile is plain paper.
 */
@Composable
private fun TemplateThumbnail(row: TemplateRow) {
    val shape = MaterialTheme.shapes.small
    val effect = CensorkaTheme.colors.overlay.inkSoft
    Canvas(
        modifier =
            Modifier
                .size(width = ComponentSizes.templateThumbnailWidth, height = ComponentSizes.templateThumbnailHeight)
                .clip(shape)
                .background(ArtColors.tilePaper)
                .border(Strokes.hairline, MaterialTheme.colorScheme.outline, shape),
    ) {
        val size = row.imageSize
        if (size.width <= 0 || size.height <= 0) return@Canvas
        val scale = min(this.size.width / size.width, this.size.height / size.height)
        val left = (this.size.width - size.width * scale) / 2f
        val top = (this.size.height - size.height * scale) / 2f
        val toTile =
            Matrix().apply {
                translate(left, top)
                scale(scale, scale)
            }
        clipRect(left, top, left + size.width * scale, top + size.height * scale) {
            row.layers.forEach { layer ->
                val colour = (layer.style as? RedactionStyle.Solid)?.let { Color(OPAQUE or it.rgb) } ?: effect
                when (val pixels = layer.shapeIn(size)) {
                    is LayerShape.Stroke -> {
                        val path =
                            Path().apply {
                                pixels.points.firstOrNull()?.let { moveTo(it.x, it.y) }
                                pixels.points.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                        path.transform(toTile)
                        drawPath(path, colour, style = Stroke(pixels.width * scale))
                    }

                    is LayerShape.Region -> {
                        drawPath(regionPath(pixels.parts).also { it.transform(toTile) }, colour)
                    }
                }
            }
        }
    }
}

private const val OPAQUE = 0xFF000000.toInt()
