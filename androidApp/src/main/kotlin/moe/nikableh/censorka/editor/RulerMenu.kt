package moe.nikableh.censorka.editor

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.DpOffset
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.settings.SnapSteps
import moe.nikableh.censorka.theme.IconSizes
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.theme.Spacing
import moe.nikableh.censorka.ui.text

/**
 * The ruler button at the end of the options row and its menu: Type angle, Match angle, Reset ruler, a Step row
 * with the current [snapStep] and the Snap to layers switch. The Step row swaps the menu's rows for frame 45's step choices.
 */
@Composable
fun RulerMenuButton(
    snapStep: Int?,
    snapToLayers: Boolean,
    actions: RulerActions,
    modifier: Modifier = Modifier,
    raised: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf(false) }
    val description = stringResource(R.string.ruler_actions)
    Box(modifier) {
        OptionChip(
            onClick = {
                // Reset on open, not on close, so the rows do not swap while the menu fades out
                steps = false
                open = true
            },
            on = open,
            square = true,
            raised = raised,
            modifier =
                Modifier.semantics {
                    contentDescription = description
                    selected = open
                },
        ) {
            Icon(painterResource(R.drawable.ic_angle), contentDescription = null, modifier = Modifier.size(IconSizes.medium))
        }
        EditorMenu(expanded = open, onDismiss = { open = false }, offset = ChipMenuOffset) {
            if (steps) {
                // Frame 45's choices: Off, a divider, then every step with a check on the current one
                val pick = { value: Int? ->
                    open = false
                    actions.onSnapStepSelect(value)
                }
                SnapStepItem(stringResource(R.string.snap_off), checked = snapStep == null) { pick(null) }
                MenuDivider()
                SnapSteps.all.forEach { value ->
                    SnapStepItem(stringResource(R.string.editor_angle, value), checked = snapStep == value) { pick(value) }
                }
            } else {
                listOf(
                    Triple(R.drawable.ic_keyboard, R.string.ruler_type_angle, actions.onAngleClick),
                    Triple(R.drawable.ic_match_angle, R.string.match_angle, actions.onMatchAngleClick),
                    Triple(R.drawable.ic_reset, R.string.ruler_reset, actions.onReset),
                ).forEach { (icon, label, onClick) ->
                    MenuRow(
                        icon,
                        stringResource(label),
                        onClick = {
                            open = false
                            onClick()
                        },
                    )
                }
                MenuDivider()
                MenuRow(R.drawable.ic_magnet, stringResource(R.string.editor_snap_step), onClick = { steps = true }) {
                    Text(
                        text = if (snapStep == null) stringResource(R.string.snap_off) else stringResource(R.string.editor_angle, snapStep),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        modifier = Modifier.size(IconSizes.xsmall),
                    )
                }
                // The menu stays open, so the switch shows what the tap did
                MenuRow(
                    R.drawable.ic_layers,
                    stringResource(R.string.settings_snap_to_layers),
                    onClick = actions.onSnapToLayersClick,
                    modifier =
                        Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(snapToLayers)
                        },
                ) { Switch(checked = snapToLayers, onCheckedChange = null) }
            }
        }
    }
}

@Composable
private fun MenuRow(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    DropdownMenuItem(
        text = { Text(text = label, style = MaterialTheme.typography.bodyLarge, maxLines = 1) },
        onClick = onClick,
        modifier = modifier.height(Sizes.controlLarge).clip(MaterialTheme.shapes.medium),
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(IconSizes.small)) },
        trailingIcon =
            trailing?.let {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8), verticalAlignment = Alignment.CenterVertically) { it() }
                }
            },
        colors =
            MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    )
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = Spacing.s4, vertical = Spacing.s4),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

// A menu over the options row opens above its chip, so a negative y widens the gap to frame 45's
private val ChipMenuOffset = DpOffset(-Spacing.s16, -Spacing.s8)

@Composable
private fun SnapStepItem(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge) },
        onClick = onClick,
        modifier =
            Modifier
                .height(Sizes.controlLarge)
                .clip(MaterialTheme.shapes.medium)
                .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .semantics {
                    role = Role.RadioButton
                    selected = checked
                },
        leadingIcon = {
            Box(Modifier.size(IconSizes.large), contentAlignment = Alignment.Center) {
                if (checked) Icon(painterResource(R.drawable.ic_check), null, modifier = Modifier.size(IconSizes.medium))
            }
        },
        colors =
            MenuDefaults.itemColors(
                textColor = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        contentPadding = PaddingValues(horizontal = Spacing.s12),
    )
}
