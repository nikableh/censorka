package moe.nikableh.censorka.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.BuiltInFont

/** The files of a font the app comes with. */
fun BuiltInFont.resources(): List<Int> =
    when (this) {
        BuiltInFont.RobotoFlex -> listOf(R.font.roboto_flex)
        BuiltInFont.RobotoMono -> listOf(R.font.roboto_mono)
        BuiltInFont.ComicRelief -> listOf(R.font.comic_relief_regular, R.font.comic_relief_bold)
        BuiltInFont.Tinos -> listOf(R.font.tinos_regular, R.font.tinos_bold)
        BuiltInFont.Oswald -> listOf(R.font.oswald)
        BuiltInFont.Lobster -> listOf(R.font.lobster)
    }

/** The app's fonts alone, for an editor that is given no others. */
@Composable
internal fun rememberBuiltInFonts(): AndroidFonts {
    val resources = LocalResources.current
    return remember(resources) { AndroidFonts(resources, BuiltInFont::resources) { "" } }
}
