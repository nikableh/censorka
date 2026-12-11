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
import moe.nikableh.censorka.settings.SettingsRoute
import moe.nikableh.censorka.start.StartRoute

/**
 * [sharedImage] is a content URI from a share. Every screen above Start is popped first, because a live editor would
 * keep autosaving the old history over the new image. Start imports it and calls [onSharedImageTake].
 */
@Composable
fun CensorkaNavigation(
    sharedImage: String?,
    onSharedImageTake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(StartKey)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    LaunchedEffect(sharedImage) {
        if (sharedImage != null) {
            while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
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
                        onAboutClick = { backStack.add(AboutKey) },
                        onSettingsClick = { backStack.add(SettingsKey) },
                        onOpenEditor = { if (backStack.lastOrNull() != EditorKey) backStack.add(EditorKey) },
                    )
                }
                entry<EditorKey> { EditorRoute(onLeave = back) }
                entry<SettingsKey> { SettingsRoute(onBack = back) }
                entry<AboutKey> { AboutRoute(onBack = back) }
            },
    )
}
