package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.document.TextRanges
import moe.nikableh.censorka.domain.document.TextSize
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.FontWeights
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.CensorkaBottomSheet
import moe.nikableh.censorka.ui.GroupPosition
import moe.nikableh.censorka.ui.ListRow
import moe.nikableh.censorka.ui.MessageHost
import moe.nikableh.censorka.ui.TrailingIcon
import moe.nikableh.censorka.ui.editor.FontSource
import moe.nikableh.censorka.ui.editor.TextSheetState
import moe.nikableh.censorka.ui.editor.TextTab
import moe.nikableh.censorka.ui.editor.source
import kotlin.math.roundToInt

/** What a sheet's colour row does besides taking a swatch. */
data class ColourActions(
    val onSelect: (Int) -> Unit = {},
    val onCustomClick: () -> Unit = {},
    val onEyedropperClick: () -> Unit = {},
)

/**
 * How a text looks, in six groups with a chip each. A dot marks an outline, a shadow or a background that is on. The
 * sheet keeps one height, so the text above it stays where it is. While [TextSheetState.fonts] is open the list of fonts
 * takes the place of the groups.
 */
@Composable
fun TextSheet(
    state: TextSheetState,
    recentColours: List<Int>,
    fonts: AndroidFonts,
    actions: TextActions,
    colours: ColourActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState? = null,
    inPanel: Boolean = false,
) {
    if (inPanel) {
        SidePanel(modifier = modifier, onClose = onDismiss) {
            TextSheetHeader(state, Layout.pageMargin, actions)
            TextSheetPane(
                state = state,
                recentColours = recentColours,
                fonts = fonts,
                actions = actions,
                colours = colours,
                modifier = Modifier.weight(1f).padding(start = Layout.pageMargin, end = Layout.pageMargin, bottom = Sizes.bottomInset),
            )
        }
        return
    }
    CensorkaBottomSheet(onDismiss = onDismiss, modifier = modifier) {
        TextSheetHeader(state, Spacing.s20, actions)
        // A message lies over the pane, since a sheet that grew for it would cover the text
        Box(Modifier.weight(1f, fill = false)) {
            TextSheetPane(
                state = state,
                recentColours = recentColours,
                fonts = fonts,
                actions = actions,
                colours = colours,
                // A drag in the pane never moves the sheet, since sliders fill most of it
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .nestedScroll(KeepsRest)
                        .height(ComponentSizes.textPane)
                        .padding(horizontal = Spacing.s20),
            )
            if (snackbar != null) MessageHost(snackbar, Modifier.align(Alignment.BottomCenter), bottomOffset = Sizes.bottomInset)
        }
    }
}

/** Stays while the pane under it scrolls. */
@Composable
private fun TextSheetHeader(
    state: TextSheetState,
    margin: Dp,
    actions: TextActions,
) {
    val list = state.fonts
    // Back does what the arrow does
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = list != null,
        onBackCompleted = actions.fonts.onClose,
    )
    Column {
        // As high with the back button as without it, so the sheet keeps its height
        Row(
            modifier = Modifier.height(Sizes.controlLarge).padding(horizontal = margin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (list != null) FontsBackButton(actions.fonts.onClose)
            SheetTitle(stringResource(if (list == null) R.string.text_sheet_title else R.string.fonts_title))
        }
        if (list ==
            null
        ) {
            TextTabs(state, margin, actions.onTabSelect)
        } else {
            FontSourceChips(list.source, margin, actions.fonts.onSourceSelect)
        }
    }
}

@Composable
private fun TextSheetPane(
    state: TextSheetState,
    recentColours: List<Int>,
    fonts: AndroidFonts,
    actions: TextActions,
    colours: ColourActions,
    modifier: Modifier = Modifier,
) {
    val list = state.fonts
    if (list != null) {
        FontList(list, state, fonts, actions.fonts, modifier)
        return
    }
    // Each group starts at its top
    val scroll = remember(state.tab) { ScrollState(0) }
    Column(modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(Spacing.s20)) {
        TextGroup(state, recentColours, fonts, actions, colours)
    }
}

/** Takes what a scroll leaves over, which would move the sheet. */
private object KeepsRest : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity = available
}

@Composable
private fun TextTabs(
    state: TextSheetState,
    margin: Dp,
    onSelect: (TextTab) -> Unit,
) {
    val look = state.text.look
    ChipRow(margin) {
        TextTab.entries.forEach { tab ->
            val on =
                when (tab) {
                    TextTab.Outline -> look.outline.on
                    TextTab.Shadow -> look.shadow.on
                    TextTab.Background -> look.background.on
                    else -> false
                }
            TabChip(tab.title(), picked = tab == state.tab, dot = on) { onSelect(tab) }
        }
    }
}

/** Chips that pick what a sheet shows under them. They reach the sheet's edges and scroll where they do not fit. */
@Composable
internal fun ChipRow(
    margin: Dp,
    content: @Composable () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .padding(vertical = Spacing.s12)
                .fillMaxWidth()
                .shadedScroll(rememberScrollState(), vertical = false)
                .padding(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
    ) { content() }
}

@Composable
internal fun TabChip(
    title: String,
    picked: Boolean,
    dot: Boolean = false,
    onClick: () -> Unit,
) {
    val onLabel = stringResource(R.string.text_on)
    OptionChip(
        onClick = onClick,
        on = picked,
        raised = false,
        modifier =
            Modifier.scrolledIntoView(picked).semantics {
                role = Role.Tab
                selected = picked
                if (dot) stateDescription = onLabel
            },
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (dot) Box(Modifier.size(ComponentSizes.bullet).background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun TextTab.title(): String =
    stringResource(
        when (this) {
            TextTab.Font -> R.string.text_tab_font
            TextTab.Spacing -> R.string.text_tab_spacing
            TextTab.Colour -> R.string.text_tab_colour
            TextTab.Outline -> R.string.text_tab_outline
            TextTab.Shadow -> R.string.text_tab_shadow
            TextTab.Background -> R.string.text_tab_background
        },
    )

@Composable
private fun ColumnScope.TextGroup(
    state: TextSheetState,
    recentColours: List<Int>,
    fonts: AndroidFonts,
    actions: TextActions,
    colours: ColourActions,
) {
    val look = state.text.look
    val change = actions.onLookChange
    when (state.tab) {
        TextTab.Font -> {
            FontGroup(state, fonts, actions)
        }

        TextTab.Spacing -> {
            SpacingGroup(state, change)
        }

        TextTab.Colour -> {
            ColourSetting(look.rgb, recentColours, colours)
            PercentSetting(R.string.text_opacity, look.opacity, TextRanges.opacity) { change(look.copy(opacity = it)) }
        }

        TextTab.Outline -> {
            val outline = look.outline
            OffOn(outline.on) { change(look.outlined(it)) }
            if (outline.on) {
                ColourSetting(outline.rgb, recentColours, colours)
                PercentSetting(R.string.text_thickness, outline.thickness, TextRanges.outline) {
                    change(look.copy(outline = outline.copy(thickness = it)))
                }
            }
        }

        TextTab.Shadow -> {
            val shadow = look.shadow
            OffOn(shadow.on) { change(look.copy(shadow = shadow.copy(on = it))) }
            if (shadow.on) {
                ColourSetting(shadow.rgb, recentColours, colours)
                PercentSetting(R.string.text_blur, shadow.blur, TextRanges.shadowBlur) {
                    change(look.copy(shadow = shadow.copy(blur = it)))
                }
                PercentSetting(R.string.text_distance, shadow.distance, TextRanges.shadowDistance) {
                    change(look.copy(shadow = shadow.copy(distance = it)))
                }
                IntSetting(
                    label = R.string.text_shadow_angle,
                    text = stringResource(R.string.editor_angle, shadow.angle),
                    value = shadow.angle,
                    range = TextRanges.angle,
                ) { change(look.copy(shadow = shadow.copy(angle = it))) }
            }
        }

        TextTab.Background -> {
            val background = look.background
            OffOn(background.on) { change(look.backed(it)) }
            if (background.on) {
                ColourSetting(background.rgb, recentColours, colours)
                PercentSetting(R.string.text_padding, background.padding, TextRanges.padding) {
                    change(look.copy(background = background.copy(padding = it)))
                }
                PercentSetting(R.string.text_round_corners, background.roundness, TextRanges.roundness) {
                    change(look.copy(background = background.copy(roundness = it)))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.FontGroup(
    state: TextSheetState,
    fonts: AndroidFonts,
    actions: TextActions,
) {
    val look = state.text.look
    val change = actions.onLookChange
    Labelled(stringResource(R.string.text_typeface)) {
        ListRow(
            title = look.fontName(),
            titleStyle = fonts.nameStyle(look),
            supporting =
                if (state.fontGone) {
                    stringResource(R.string.fonts_gone)
                } else {
                    stringResource(R.string.fonts_kind_and_traits, look.font.source.title(), state.traits.summary())
                },
            supportingColor = if (state.fontGone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            position = GroupPosition.Single,
            interactionModifier = Modifier.clickable(role = Role.Button, onClick = actions.fonts.onOpen),
        ) { TrailingIcon(R.drawable.ic_chevron_right) }
    }
    Setting(
        label = R.string.text_size,
        value = stringResource(R.string.editor_pixels, state.text.size.roundToInt()),
        position = TextSize.scale.position(state.sizePercent),
        onMove = { actions.onSizeChange(TextSize.scale.valueAt(it)) },
    )
    WeightSetting(look, state.traits.weights, change)
    Labelled(stringResource(R.string.text_style)) {
        val plain = MaterialTheme.typography.titleMedium
        Segments(count = 4) { index ->
            when (index) {
                0 -> {
                    StyleToggle("I", R.string.text_italic, look.italic, plain.copy(fontStyle = FontStyle.Italic)) {
                        change(look.copy(italic = it))
                    }
                }

                1 -> {
                    StyleToggle("U", R.string.text_underline, look.underline, plain.copy(textDecoration = TextDecoration.Underline)) {
                        change(look.copy(underline = it))
                    }
                }

                2 -> {
                    StyleToggle(
                        "S",
                        R.string.text_strikethrough,
                        look.strikethrough,
                        plain.copy(textDecoration = TextDecoration.LineThrough),
                    ) { change(look.copy(strikethrough = it)) }
                }

                else -> {
                    StyleToggle("AA", R.string.text_capitals, look.capitals, plain) { change(look.copy(capitals = it)) }
                }
            }
        }
    }
}

@Composable
private fun SegmentScope.StyleToggle(
    letters: String,
    label: Int,
    on: Boolean,
    style: TextStyle,
    onChange: (Boolean) -> Unit,
) {
    val name = stringResource(label)
    ToggleSegment(on, onChange, Modifier.semantics { contentDescription = name }) { Text(letters, style = style) }
}

@Composable
private fun WeightSetting(
    look: TextLook,
    weights: FontWeights,
    onChange: (TextLook) -> Unit,
) {
    val range =
        when (weights) {
            is FontWeights.Sliding -> weights.range
            is FontWeights.Steps -> weights.weights.first()..weights.weights.last()
        }
    val shown = weights.nearest(look.weight)
    IntSetting(
        label = R.string.text_weight,
        text = if (range.first == range.last) stringResource(R.string.text_one_weight) else weightLabel(shown),
        value = shown,
        range = range,
    ) { moved ->
        val rounded = if (weights is FontWeights.Sliding) (moved / WEIGHT_STEP.toFloat()).roundToInt() * WEIGHT_STEP else moved
        onChange(look.copy(weight = weights.nearest(rounded)))
    }
}

@Composable
private fun ColumnScope.SpacingGroup(
    state: TextSheetState,
    onChange: (TextLook) -> Unit,
) {
    val look = state.text.look
    // One line has nothing to line up with
    if ('\n' in state.text.words) {
        Labelled(stringResource(R.string.text_align)) {
            Segments(count = TextAlignment.entries.size) { index ->
                val alignment = TextAlignment.entries[index]
                val name = stringResource(alignment.label())
                ChoiceSegment(
                    look.alignment == alignment,
                    onClick = { onChange(look.copy(alignment = alignment)) },
                    modifier = Modifier.semantics { contentDescription = name },
                ) { Icon(painterResource(alignment.icon()), contentDescription = null, modifier = Modifier.size(IconSizes.medium)) }
            }
        }
    }
    PercentSetting(R.string.text_letter_spacing, look.letterSpacing, TextRanges.letterSpacing) { onChange(look.copy(letterSpacing = it)) }
    val lines = TextRanges.lineSpacing
    Setting(
        label = R.string.text_line_spacing,
        value = stringResource(R.string.text_line_spacing_value, look.lineSpacing),
        position = (look.lineSpacing - lines.start) / (lines.endInclusive - lines.start),
        onMove = {
            val moved = lines.start + it * (lines.endInclusive - lines.start)
            onChange(look.copy(lineSpacing = (moved * LINE_STEPS).roundToInt() / LINE_STEPS))
        },
    )
    val widths = state.traits.widths
    IntSetting(
        label = R.string.text_width,
        text = if (widths == null) stringResource(R.string.text_one_width) else stringResource(R.string.text_percent, look.width),
        value = look.width,
        range = widths ?: look.width..look.width,
    ) { onChange(look.copy(width = it)) }
}

private fun TextAlignment.label(): Int =
    when (this) {
        TextAlignment.Left -> R.string.text_align_left
        TextAlignment.Centre -> R.string.text_align_centre
        TextAlignment.Right -> R.string.text_align_right
    }

@DrawableRes
private fun TextAlignment.icon(): Int =
    when (this) {
        TextAlignment.Left -> R.drawable.ic_align_left
        TextAlignment.Centre -> R.drawable.ic_align_centre
        TextAlignment.Right -> R.drawable.ic_align_right
    }

@Composable
private fun OffOn(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SegmentedRow(
        options = listOf(stringResource(R.string.text_off), stringResource(R.string.text_on)),
        selected = if (on) 1 else 0,
        onSelect = { onChange(it == 1) },
    )
}

@Composable
private fun ColourSetting(
    rgb: Int,
    recentColours: List<Int>,
    actions: ColourActions,
) {
    Labelled(stringResource(R.string.style_colour), colourLabel(rgb)) {
        ColourRow(rgb, recentColours, actions.onSelect, actions.onCustomClick, actions.onEyedropperClick)
    }
}

@Composable
internal fun Labelled(
    label: String,
    value: String? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        ValueLabel(label, value)
        content()
    }
}

@Composable
private fun PercentSetting(
    label: Int,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) = IntSetting(label, stringResource(R.string.text_percent, value), value, range, onChange)

/** A slider over [range]. One value alone cannot be moved, and [text] says so. */
@Composable
private fun IntSetting(
    label: Int,
    text: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    val room = range.last - range.first
    Setting(
        label = label,
        value = text,
        position = if (room == 0) 0.5f else (value - range.first) / room.toFloat(),
        onMove = { onChange((range.first + it * room).roundToInt()) },
        enabled = room > 0,
    )
}

@Composable
private fun Setting(
    label: Int,
    value: String,
    position: Float,
    onMove: (Float) -> Unit,
    enabled: Boolean = true,
) {
    val name = stringResource(label)
    Column(Modifier.semantics { if (!enabled) stateDescription = value }) {
        ValueLabel(name, value)
        SheetSlider(value = position, onValueChange = onMove, label = name, enabled = enabled)
    }
}

/** "Bold, 700" for the weights that have a name, and the number alone for the others. */
@Composable
private fun weightLabel(weight: Int): String {
    val name =
        when (weight) {
            100 -> R.string.text_weight_thin
            300 -> R.string.text_weight_light
            400 -> R.string.text_weight_regular
            500 -> R.string.text_weight_medium
            700 -> R.string.text_weight_bold
            900 -> R.string.text_weight_black
            else -> return stringResource(R.string.text_weight_value, weight)
        }
    return stringResource(R.string.text_weight_named, weight, stringResource(name))
}

/** "Any weight, any width", "2 weights" or "One weight". */
@Composable
internal fun FontTraits.summary(): String {
    val weights =
        when (val weights = weights) {
            is FontWeights.Sliding -> {
                stringResource(R.string.text_any_weight)
            }

            is FontWeights.Steps -> {
                val count = weights.weights.size
                if (count == 1) stringResource(R.string.text_one_weight) else pluralStringResource(R.plurals.text_weights, count, count)
            }
        }
    return listOfNotNull(weights, if (widths != null) stringResource(R.string.text_any_width) else null).joinToString(", ")
}

@Composable
internal fun FontSource.title(): String =
    stringResource(
        when (this) {
            FontSource.BuiltIn -> R.string.fonts_built_in
            FontSource.Phone -> R.string.fonts_phone
            FontSource.Added -> R.string.fonts_added
        },
    )

@Composable
internal fun TextLook.fontName(): String = if (isCondensedBlack) stringResource(R.string.fonts_condensed_black) else font.displayName()

@Composable
internal fun TextFont.displayName(): String =
    when (this) {
        is TextFont.Phone -> {
            family
        }

        is TextFont.Added -> {
            name
        }

        is TextFont.BuiltIn -> {
            stringResource(
                when (font) {
                    BuiltInFont.RobotoFlex -> R.string.fonts_roboto_flex
                    BuiltInFont.RobotoMono -> R.string.fonts_roboto_mono
                    BuiltInFont.ComicRelief -> R.string.fonts_comic_relief
                    BuiltInFont.Tinos -> R.string.fonts_tinos
                    BuiltInFont.Oswald -> R.string.fonts_oswald
                    BuiltInFont.Lobster -> R.string.fonts_lobster
                },
            )
        }
    }

private const val WEIGHT_STEP = 10

/** Line spacing moves by a twentieth of the size. */
private const val LINE_STEPS = 20f
