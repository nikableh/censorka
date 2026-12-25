package moe.nikableh.censorka.shell

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import moe.nikableh.censorka.about.AboutRoute
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.editor.EditorRoute
import moe.nikableh.censorka.export.ExportRoute
import moe.nikableh.censorka.render.AndroidFonts
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.settings.SettingsRoute
import moe.nikableh.censorka.start.StartRoute
import moe.nikableh.censorka.ui.export.EditorRequest
import kotlin.random.Random

/**
 * For an [outsideRequest], screens above the editor are popped, and an open editor is asked once to leave as back
 * does, keeping a draft that has an edit. Start takes the request once it is the only
 * screen and calls [onOutsideRequestTake]. An editor whose draft cannot be deleted stays open, and the request waits
 * until the user leaves it.
 *
 * Show and Review on Export leave a request here, since each screen's ViewModel lives in its own entry. The editor
 * applies it once it is on top again. Home on Export has left the image by then, and goes to Start past the editor.
 */
@Composable
fun CensorkaNavigation(
    outsideRequest: OutsideRequest?,
    onOutsideRequestTake: () -> Unit,
    previewRendering: PreviewRendering,
    fonts: AndroidFonts,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(StartKey)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    var editorRequest by rememberSaveable { mutableStateOf<EditorRequest?>(null) }
    // One leave per request, so an editor that stays after a failed delete is not closed again on its next return or
    // after the activity is recreated
    var editorLeave by rememberSaveable { mutableStateOf(false) }
    var leaveAskedFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(outsideRequest) {
        // Cleared once Start takes the request, so the same file shared again later asks again
        val request = outsideRequest?.encode()
        if (request == null) leaveAskedFor = null
        if (request != null && request != leaveAskedFor) {
            leaveAskedFor = request
            while (backStack.size > 1 && backStack.last() !is EditorKey) backStack.removeAt(backStack.lastIndex)
            editorLeave = backStack.last() is EditorKey
        }
    }
    val density = LocalDensity.current
    val gesture = rememberBackGesture()
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = back,
        transitionSpec = { openScreen(density) },
        popTransitionSpec = { closeScreen(density) },
        predictivePopTransitionSpec = { followBackGesture() },
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        entryProvider =
            entryProvider {
                entry<StartKey> { key ->
                    ScreenFrame(gesture, backStack, key) {
                        StartRoute(
                            outsideRequest = outsideRequest.takeIf { backStack.size == 1 },
                            onOutsideRequestTake = onOutsideRequestTake,
                            previewRendering = previewRendering,
                            onAboutClick = { backStack.add(AboutKey) },
                            onSettingsClick = { backStack.add(SettingsKey) },
                            onOpenEditor = { draft ->
                                if (backStack.lastOrNull() !is EditorKey) backStack.add(EditorKey(draft.value, Random.nextLong()))
                            },
                            // A back gesture seeks toward Start, so it counts as in view from the gesture's start
                            inView = LocalNavAnimatedContentScope.current.transition.targetState == EnterExitState.Visible,
                        )
                    }
                }
                entry<EditorKey> { key ->
                    val onTop = backStack.lastOrNull() == key
                    ScreenFrame(gesture, backStack, key) {
                        EditorRoute(
                            draft = DraftId(key.draft),
                            previewRendering = previewRendering,
                            fonts = fonts,
                            leaveRequested = editorLeave && onTop,
                            onLeave = back,
                            onLeaveRequestConsume = { editorLeave = false },
                            onOpenExport = { if (backStack.lastOrNull() == key) backStack.add(ExportKey(key.draft, Random.nextLong())) },
                            editorRequest = editorRequest.takeIf { onTop },
                            onEditorRequestConsume = { editorRequest = null },
                        )
                    }
                }
                entry<ExportKey> { key ->
                    ScreenFrame(gesture, backStack, key) {
                        ExportRoute(
                            draft = DraftId(key.draft),
                            previewRendering = previewRendering,
                            onBack = back,
                            // Export and the editor under it go as one step, so the editor does not show on the way
                            onHome = { if (backStack.lastOrNull() == key) backStack.removeAll { it is ExportKey || it is EditorKey } },
                            onEditorRequest = { request ->
                                if (backStack.lastOrNull() == key) {
                                    editorRequest = request
                                    back()
                                }
                            },
                        )
                    }
                }
                entry<SettingsKey> { key -> ScreenFrame(gesture, backStack, key) { SettingsRoute(onBack = back) } }
                entry<AboutKey> { key -> ScreenFrame(gesture, backStack, key) { AboutRoute(onBack = back) } }
            },
    )
}
