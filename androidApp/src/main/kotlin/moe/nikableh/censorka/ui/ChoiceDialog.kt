package moe.nikableh.censorka.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import moe.nikableh.censorka.R
import moe.nikableh.censorka.theme.ComponentSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.theme.Strokes

/** One option in a [ChoiceDialog]. */
data class Choice<T>(
    val value: T,
    val label: String,
    val supporting: String? = null,
)

/** A radio list dialog. Picking an option applies it and closes the dialog. Cancel keeps the current value. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppDialog(onDismiss = onDismiss, modifier = modifier, contentModifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(text = title, style = MaterialTheme.typography.headlineSmallEmphasized)
        Column(
            modifier =
                Modifier
                    .padding(top = Spacing.s16)
                    .bleedStart(Spacing.s12)
                    .selectableGroup(),
        ) {
            choices.forEach { choice ->
                ChoiceRow(choice = choice, selected = choice.value == selected, onClick = { onSelect(choice.value) })
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.s12),
            horizontalArrangement = Arrangement.End,
        ) {
            DialogTextButton(stringResource(R.string.action_cancel), onDismiss)
        }
    }
}

@Composable
private fun <T> ChoiceRow(
    choice: Choice<T>,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.row)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(top = Spacing.s6, bottom = Spacing.s6, end = Spacing.s12),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s16),
    ) {
        Box(modifier = Modifier.size(Sizes.control), contentAlignment = Alignment.Center) {
            RadioMark(selected = selected)
        }
        // The first line centres on the radio, and a supporting line hangs below it
        Column(modifier = Modifier.padding(top = Spacing.s10)) {
            Text(
                text = choice.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (choice.supporting != null) {
                Text(
                    text = choice.supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// The token radio has a 10 dp dot where M3's RadioButton draws 12, so it is drawn here.
@Composable
private fun RadioMark(selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = Modifier.size(ComponentSizes.radioRing)) {
        val stroke = Strokes.regular.toPx()
        drawCircle(color = color, radius = (size.minDimension - stroke) / 2, style = Stroke(width = stroke))
        if (selected) {
            drawCircle(
                color = color,
                radius = ComponentSizes.radioDot.toPx() / 2,
                center = Offset(size.width / 2, size.height / 2),
            )
        }
    }
}

/** Pulls content [amount] past the start edge, like a negative margin. */
private fun Modifier.bleedStart(amount: Dp) =
    layout { measurable, constraints ->
        val bleed = amount.roundToPx()
        val placeable =
            measurable.measure(
                constraints.copy(maxWidth = constraints.maxWidth + bleed, minWidth = constraints.minWidth + bleed),
            )
        layout(placeable.width - bleed, placeable.height) { placeable.place(-bleed, 0) }
    }
