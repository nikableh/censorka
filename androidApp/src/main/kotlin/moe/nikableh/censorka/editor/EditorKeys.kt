package moe.nikableh.censorka.editor

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.LayerSelection

/** Any press or key lands a dial's coast before it does its own work, so that undo and the rest act on the finished change. */
internal fun Modifier.landsCoast(editState: CanvasEditState): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) editState.landCoast()
        false
    }.pointerInput(editState) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) editState.landCoast()
            }
        }
    }

/**
 * Ctrl+Z, Ctrl+Shift+Z, R for the ruler, `[` and `]` for the brush, and the arrows and Delete for the selected layer or
 * group. They do what the buttons do, so they wait while a dialog, crop, a pick for the style sheet or typing has the editor. A focused control gets its keys
 * first, and the arrows and Delete reach a layer and Space holds to compare with the Hand only while no control has the focus.
 */
@Composable
internal fun Modifier.editorKeys(
    state: EditorUiState.Ready?,
    actions: EditorActions,
    onLockedEdit: () -> Unit,
): Modifier {
    val focus = remember { FocusRequester() }
    var anyFocused by remember { mutableStateOf(false) }
    var selfFocused by remember { mutableStateOf(false) }
    var spaceHeld by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(state)
    val currentActions by rememberUpdatedState(actions)
    // A key up that goes to another window or control never arrives here
    LaunchedEffect(selfFocused) {
        if (!selfFocused && spaceHeld) {
            spaceHeld = false
            currentActions.onCompareChange(false)
        }
    }
    // A control that had the focus may go away, such as a closed panel's, and the keys would go with it
    val typing = state?.typing != null
    LaunchedEffect(anyFocused, typing) { if (!anyFocused && !typing) focus.requestFocus() }
    return this
        .onFocusChanged {
            anyFocused = it.hasFocus
            selfFocused = it.isFocused
        }.onKeyEvent { event ->
            if (event.key == Key.Spacebar && event.type == KeyEventType.KeyUp && spaceHeld) {
                spaceHeld = false
                actions.onCompareChange(false)
                return@onKeyEvent true
            }
            val ready =
                current?.takeIf { it.crop == null && it.dialog == null && it.pick == null && it.typing == null } ?: return@onKeyEvent false
            if (event.key == Key.Spacebar && selfFocused && ready.tool == EditorTool.Hand) {
                if (event.type == KeyEventType.KeyDown && !spaceHeld) {
                    spaceHeld = true
                    actions.onCompareChange(true)
                }
                return@onKeyEvent true
            }
            handleKey(event, ready, actions, onLayers = selfFocused, onLockedEdit)
        }.focusRequester(focus)
        .focusable()
        .pointerInput(Unit) {
            awaitEachGesture {
                // Only presses no control took, which are the ones on the image
                awaitFirstDown(requireUnconsumed = true)
                if (current?.typing == null) focus.requestFocus()
            }
        }
}

private fun handleKey(
    event: KeyEvent,
    state: EditorUiState.Ready,
    actions: EditorActions,
    onLayers: Boolean,
    onLockedEdit: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val repeated = event.nativeKeyEvent.repeatCount > 0
    if (event.isCtrlPressed) {
        if (event.key != Key.Z) return false
        if (event.isShiftPressed) actions.onRedoClick() else actions.onUndoClick()
        return true
    }
    when (event.key) {
        Key.R -> {
            if (!repeated) actions.ruler.onToggle()
        }

        Key.LeftBracket -> {
            actions.onBrushStep(false)
        }

        Key.RightBracket -> {
            actions.onBrushStep(true)
        }

        else -> {
            val layer = state.selection.layer
            val group = state.selection.group.isNotEmpty()
            if (!onLayers || (layer == null && !group)) return false
            val locked = layer != null && !layer.edit.isAvailable
            if (event.key == Key.Delete) {
                when {
                    repeated -> Unit
                    locked -> onLockedEdit()
                    group -> actions.layers.onGroupDeleteClick()
                    layer != null -> actions.layers.onDeleteClick(layer.id)
                }
                return true
            }
            val direction = event.key.direction() ?: return false
            val step = if (event.isShiftPressed) LayerSelection.LONG_NUDGE else 1f
            val delta = Point(direction.x * step, direction.y * step)
            when {
                locked -> onLockedEdit()
                repeated -> actions.layers.onNudgeRepeat(delta)
                else -> actions.layers.onNudge(delta)
            }
        }
    }
    return true
}

private fun Key.direction(): Point? =
    when (this) {
        Key.DirectionLeft -> Point(-1f, 0f)
        Key.DirectionRight -> Point(1f, 0f)
        Key.DirectionUp -> Point(0f, -1f)
        Key.DirectionDown -> Point(0f, 1f)
        else -> null
    }
