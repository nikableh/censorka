package moe.nikableh.censorka.data.font

import dev.zacsweers.metro.Inject
import moe.nikableh.censorka.platform.AppPaths
import okio.ByteString.Companion.encodeUtf8

/** Where the font files the user added are kept, each by the name the font gives itself. */
@Inject
class AddedFontFiles(
    private val paths: AppPaths,
) {
    /** A font's name can hold any sign, so the file is named by its hash. */
    fun path(name: String): String = "${paths.fontsDir}/${name.encodeUtf8().sha256().hex()}"
}
