package moe.nikableh.censorka.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import moe.nikableh.censorka.about.AboutRoute
import moe.nikableh.censorka.editor.EditorRoute
import moe.nikableh.censorka.render.PreviewRendering
import moe.nikableh.censorka.settings.SettingsRoute
import moe.nikableh.censorka.start.StartRoute
import kotlin.random.Random

/**
 * [sharedImage] is a content URI from a share. Screens above the editor are popped, and an open editor leaves through
 * its close step, so unexported changes still ask first (frame 36). Start imports the image once it is the only
 * screen and calls [onSharedImageTake]. Keeping the image in frame 36 also calls it, which drops the share.
 */
@Composable
fun CensorkaNavigation(
    sharedImage: String?,
    onSharedImageTake: () -> Unit,
    previewRendering: PreviewRendering,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(StartKey)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    LaunchedEffect(sharedImage) {
        if (sharedImage != null) {
            while (backStack.size > 1 && backStack.last() !is EditorKey) backStack.removeAt(backStack.lastIndex)
        }
    }
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = back,
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        entryProvider =
            entryProvider {
                entry<StartKey> {
                    StartRoute(
                        sharedImage = sharedImage.takeIf { backStack.size == 1 },
                        onSharedImageTake = onSharedImageTake,
                        previewRendering = previewRendering,
                        onAboutClick = { backStack.add(AboutKey) },
                        onSettingsClick = { backStack.add(SettingsKey) },
                        onOpenEditor = { if (backStack.lastOrNull() !is EditorKey) backStack.add(EditorKey(Random.nextLong())) },
                    )
                }
                entry<EditorKey> {
                    EditorRoute(
                        previewRendering = previewRendering,
                        leaveRequested = sharedImage != null && backStack.lastOrNull() == it,
                        onLeave = back,
                        onLeaveRequestDrop = onSharedImageTake,
                    )
                }
                entry<SettingsKey> { SettingsRoute(onBack = back) }
                entry<AboutKey> { AboutRoute(onBack = back) }
            },
    )
}
