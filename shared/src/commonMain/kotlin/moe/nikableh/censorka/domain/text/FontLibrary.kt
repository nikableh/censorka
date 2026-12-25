package moe.nikableh.censorka.domain.text

import moe.nikableh.censorka.domain.document.TextFont

/** A font the list of fonts offers. */
data class OfferedFont(
    val font: TextFont,
    val traits: FontTraits,
    /** It has the letters of the text it is offered to. */
    val covers: Boolean = true,
)

/** The fonts this device can draw. The first use of each reads its file, which these functions do off the main thread. */
interface FontLibrary {
    /** The families of the phone by name, as offered to a text of [words]. */
    suspend fun phone(words: String): List<OfferedFont>

    /** What [font] can show, or null when it is gone. Ready for [moe.nikableh.censorka.domain.render.TextPainter] afterwards. */
    suspend fun read(font: TextFont): FontTraits?

    /** Whether the font file at [path] draws letters here. */
    suspend fun draws(path: String): Boolean

    /** Reads [font] again when it is next used, after its file came or went. */
    fun forget(font: TextFont.Added)
}
