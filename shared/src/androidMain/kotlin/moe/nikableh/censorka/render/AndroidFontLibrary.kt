package moe.nikableh.censorka.render

import kotlinx.coroutines.withContext
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.text.FontLibrary
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.OfferedFont
import moe.nikableh.censorka.domain.text.traits
import moe.nikableh.censorka.platform.AppDispatchers
import java.io.File

class AndroidFontLibrary(
    private val fonts: AndroidFonts,
    private val dispatchers: AppDispatchers,
) : FontLibrary {
    override suspend fun phone(words: String): List<OfferedFont> =
        withContext(dispatchers.io) {
            fonts.phone.map { (name, family) ->
                OfferedFont(TextFont.Phone(name), family.traits(), covers = family.any { it.letters.cover(words) })
            }
        }

    override suspend fun read(font: TextFont): FontTraits? = withContext(dispatchers.io) { fonts.traits(font) }

    override suspend fun draws(path: String): Boolean = withContext(dispatchers.io) { fonts.draws(File(path)) }

    override fun forget(font: TextFont.Added) = fonts.forget(font)
}

internal fun List<FamilyFont>.traits(): FontTraits = map { it.face }.traits()
