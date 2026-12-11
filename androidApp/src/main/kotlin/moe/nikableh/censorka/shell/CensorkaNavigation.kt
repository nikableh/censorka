package moe.nikableh.censorka.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import moe.nikableh.censorka.about.AboutRoute
import moe.nikableh.censorka.settings.SettingsRoute
import moe.nikableh.censorka.start.StartRoute

@Composable
fun CensorkaNavigation(modifier: Modifier = Modifier) {
    val backStack = rememberNavBackStack(StartKey)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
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
                        onAboutClick = { backStack.add(AboutKey) },
                        onSettingsClick = { backStack.add(SettingsKey) },
                    )
                }
                entry<SettingsKey> { SettingsRoute(onBack = back) }
                entry<AboutKey> { AboutRoute(onBack = back) }
            },
    )
}
