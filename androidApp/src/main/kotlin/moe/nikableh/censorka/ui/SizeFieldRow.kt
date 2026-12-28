package moe.nikableh.censorka.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing

/**
 * The width and height of [fields] side by side. The line under each names its range, and turns red with its field. The
 * one [typing] keeps what the user types, and is null while both follow another field.
 */
@Composable
fun SizeFieldRow(
    fields: SizeFields,
    ranges: Map<SizeSide, IntRange>,
    refused: Set<SizeSide>,
    digits: Int,
    onType: (SizeSide, String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    widthModifier: Modifier = Modifier,
    typing: SizeSide? = fields.typing,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        @Composable
        fun field(
            side: SizeSide,
            modifier: Modifier = Modifier,
        ) = LinkedNumberField(
            text = fields.text(side),
            typing = typing == side,
            label = stringResource(if (side == SizeSide.Width) R.string.crop_size_width else R.string.crop_size_height),
            suffix = stringResource(R.string.pixels_suffix),
            hint = ranges.getValue(side).text(),
            refused = side in refused,
            digits = digits,
            onType = { onType(side, it) },
            onDone = onDone,
            modifier = modifier.weight(1f),
        )
        field(SizeSide.Width, widthModifier)
        // Level with the borders, which lie under the floating labels
        Box(Modifier.padding(top = Spacing.s8).height(Sizes.row), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.crop_size_times),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        field(SizeSide.Height, Modifier)
    }
}

/**
 * A whole number that may follow another field. It selects its number when it gains the focus, so typing replaces it. It
 * reports what the user types, and shows the [text] the ViewModel gives it while it is not the one [typing].
 */
@Composable
fun LinkedNumberField(
    text: String,
    typing: Boolean,
    label: String,
    suffix: String,
    hint: String,
    refused: Boolean,
    digits: Int,
    onType: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(text)
    // The number put here from the state, which must not come back as typed. Null once the user types
    var followed by remember { mutableStateOf<String?>(text) }
    val currentOnType by rememberUpdatedState(onType)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            if (it != followed) {
                followed = null
                currentOnType(it)
            }
        }
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    LaunchedEffect(text, typing) {
        if (!typing && !state.text.contentEquals(text)) {
            followed = text
            state.edit {
                replace(0, length, text)
                if (focused) selectAll() else placeCursorAtEnd()
            }
        }
    }
    var textAtFocus by remember { mutableStateOf("") }
    // The tap that gave the focus puts the cursor down after onFocusChanged, so the number is selected again here. A key
    // may have come in between, and selecting what it typed would lose it to the next one
    LaunchedEffect(focused) {
        if (focused && state.text.contentEquals(textAtFocus)) state.edit { selectAll() }
    }
    val refusal = UnavailableReason.PixelsOutOfRange.text()
    OutlinedTextField(
        state = state,
        modifier =
            modifier
                .onFocusChanged {
                    if (it.isFocused) {
                        textAtFocus = state.text.toString()
                        state.edit { selectAll() }
                    }
                }.semantics { if (refused) error(refusal) },
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(label) },
        suffix = { Text(suffix) },
        supportingText = { Text(hint) },
        isError = refused,
        inputTransformation = wholeNumber(digits),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = NumberKeyboard,
        onKeyboardAction = { onDone() },
        interactionSource = interactions,
        shape = MaterialTheme.shapes.extraSmall,
        colors = numberFieldColours(),
    )
}

/** "1 to 4032", under a field that takes these numbers. */
@Composable
fun IntRange.text(): String = stringResource(R.string.crop_size_range, first, last)

/** A switch among a dialog's fields. The whole line is its target. */
@Composable
fun DialogSwitchRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.touchTarget)
                .clip(MaterialTheme.shapes.small)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
    ) {
        Text(text = text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
