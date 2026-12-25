package moe.nikableh.censorka.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.AppDialog
import moe.nikableh.censorka.ui.DialogTextButton
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.LargeButton
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.editor.FontListState
import moe.nikableh.censorka.ui.editor.FontSource
import moe.nikableh.censorka.ui.editor.TextSheetState
import moe.nikableh.censorka.ui.editor.source
import moe.nikableh.censorka.ui.groupPosition

/** Callbacks of the list of fonts in the Text sheet. */
data class FontActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onSourceSelect: (FontSource) -> Unit = {},
    val onSelect: (TextFont) -> Unit = {},
    val onCondensedBlackSelect: () -> Unit = {},
    val onAddClick: () -> Unit = {},
    val onRemoveClick: (TextFont.Added) -> Unit = {},
)

/** Its arrow, and not the room round it, lines up with the rows. */
@Composable
internal fun FontsBackButton(onClick: () -> Unit) {
    val inset = (Sizes.controlLarge - IconSizes.medium) / 2
    EditorIconButton(R.drawable.ic_arrow_back, stringResource(R.string.fonts_back), onClick, Modifier.outsideMargin(inset))
}

@Composable
internal fun FontSourceChips(
    source: FontSource,
    margin: Dp,
    onSelect: (FontSource) -> Unit,
) {
    ChipRow(margin) { FontSource.entries.forEach { TabChip(it.title(), picked = it == source) { onSelect(it) } } }
}

/** Lets the first [inset] of this lie in the margin before it. */
private fun Modifier.outsideMargin(inset: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val out = inset.roundToPx()
        layout(placeable.width - out, placeable.height) { placeable.placeRelative(-out, 0) }
    }

/** The fonts of one source, each named in its own letters. The one the text has is checked. */
@Composable
internal fun FontList(
    list: FontListState,
    state: TextSheetState,
    fonts: AndroidFonts,
    actions: FontActions,
    modifier: Modifier = Modifier,
) {
    val look = state.text.look
    val gone = look.font.takeIf { state.fontGone && it.source == list.source }
    key(list.source) {
        LazyColumn(modifier, rememberLazyListState(), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            when (list.source) {
                FontSource.BuiltIn -> {
                    builtInFonts(look, fonts, actions)
                }

                FontSource.Phone -> {
                    if (gone != null) item { GoneRow(gone) }
                    val (covering, others) = list.phone.orEmpty().partition { it.covers }
                    offered(covering, look, fonts, actions)
                    if (others.isNotEmpty()) {
                        item { ListHeading(stringResource(R.string.fonts_no_letters)) }
                        offered(others, look, fonts, actions)
                    }
                }

                FontSource.Added -> {
                    item {
                        LargeButton(
                            text = stringResource(R.string.fonts_add),
                            icon = R.drawable.ic_add,
                            onClick = actions.onAddClick,
                            modifier = Modifier.padding(bottom = Spacing.s12),
                            tonal = true,
                            enabled = !list.adding,
                        )
                    }
                    if (gone != null) item { GoneRow(gone) }
                    offered(list.added.orEmpty(), look, fonts, actions)
                    item {
                        Text(
                            text = stringResource(R.string.fonts_none_added),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = Spacing.s12),
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.builtInFonts(
    look: TextLook,
    fonts: AndroidFonts,
    actions: FontActions,
) {
    // Condensed Black is a setting of Roboto Flex, and stands after the two plain fonts
    val rows =
        BuiltInFont.entries
            .map<BuiltInFont, BuiltInFont?> { it }
            .toMutableList()
            .apply { add(2, null) }
    itemsIndexed(rows) { index, font ->
        val shown = if (font == null) TextLook().condensedBlack() else TextLook(font = TextFont.BuiltIn(font))
        val traits = remember(font) { fonts.traits(shown.font) }
        val kind = stringResource(font.kind())
        FontRow(
            look = shown,
            fonts = fonts,
            supporting =
                if (font == null ||
                    traits == null
                ) {
                    kind
                } else {
                    stringResource(R.string.fonts_kind_and_traits, kind, traits.summary())
                },
            picked = if (font == null) look.isCondensedBlack else look.font == shown.font && !look.isCondensedBlack,
            position = groupPosition(index, rows.size),
            onClick = { if (font == null) actions.onCondensedBlackSelect() else actions.onSelect(shown.font) },
        )
    }
}

/** What the font is for. */
private fun BuiltInFont?.kind(): Int =
    when (this) {
        null -> R.string.fonts_kind_meme
        BuiltInFont.RobotoFlex -> R.string.fonts_kind_plain
        BuiltInFont.RobotoMono -> R.string.fonts_kind_mono
        BuiltInFont.ComicRelief -> R.string.fonts_kind_comic
        BuiltInFont.Tinos -> R.string.fonts_kind_serif
        BuiltInFont.Oswald -> R.string.fonts_kind_captions
        BuiltInFont.Lobster -> R.string.fonts_kind_script
    }

private fun LazyListScope.offered(
    offers: List<OfferedFont>,
    look: TextLook,
    fonts: AndroidFonts,
    actions: FontActions,
) {
    itemsIndexed(offers) { index, offer ->
        val added = offer.font as? TextFont.Added
        FontRow(
            look = TextLook(font = offer.font),
            fonts = fonts,
            supporting = offer.traits.summary(),
            picked = look.font == offer.font,
            position = groupPosition(index, offers.size),
            onClick = { actions.onSelect(offer.font) },
            onRemove = added?.let { { actions.onRemoveClick(it) } },
        )
    }
}

@Composable
private fun FontRow(
    look: TextLook,
    fonts: AndroidFonts,
    supporting: String,
    picked: Boolean,
    position: GroupPosition,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val name = look.fontName()
    ListRow(
        title = name,
        titleStyle = fonts.nameStyle(look),
        supporting = supporting,
        position = position,
        interactionModifier = Modifier.selectable(selected = picked, role = Role.RadioButton, onClick = onClick),
    ) {
        if (picked) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(IconSizes.medium),
            )
        }
        if (onRemove != null) EditorIconButton(R.drawable.ic_delete, stringResource(R.string.fonts_remove, name), onRemove)
    }
}

/** The text's own font, which is not here. */
@Composable
private fun GoneRow(font: TextFont) {
    ListRow(
        title = font.displayName(),
        titleColor = CensorkaTheme.colors.onSurfaceDisabled,
        supporting = stringResource(R.string.fonts_gone),
        position = GroupPosition.Single,
        modifier = Modifier.padding(bottom = Spacing.s12),
    )
}

@Composable
private fun ListHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.s16, bottom = Spacing.s8).semantics { heading() },
    )
}

/** A font's name in its own letters. The files are read by now, since the list or the text itself asked for them. */
@Composable
internal fun AndroidFonts.nameStyle(look: TextLook): TextStyle {
    val typeface = remember(this, look.font, look.weight, look.width) { set(look.copy(italic = false)).typeface }
    return MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily(typeface))
}

@Composable
fun RemoveFontDialog(
    font: TextFont.Added,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppDialog(onDismiss = onDismiss, modifier = modifier) {
        SheetTitle(stringResource(R.string.fonts_remove_title))
        Text(
            text = stringResource(R.string.fonts_remove_body, font.name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.s16),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s24),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.End),
        ) {
            DialogTextButton(stringResource(R.string.action_cancel), onDismiss)
            DialogTextButton(stringResource(R.string.fonts_remove_confirm), onConfirm, destructive = true)
        }
    }
}
