package moe.nikableh.censorka.render

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.graphics.fonts.SystemFonts
import moe.nikableh.censorka.domain.document.BuiltInFont
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.text.FontAxis
import moe.nikableh.censorka.domain.text.FontBytes
import moe.nikableh.censorka.domain.text.FontFace
import moe.nikableh.censorka.domain.text.FontFile
import moe.nikableh.censorka.domain.text.FontLetters
import moe.nikableh.censorka.domain.text.FontTraits
import moe.nikableh.censorka.domain.text.traits
import okio.IOException
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** A font set to one look. */
class SetFont(
    val typeface: Typeface,
    /** The font has no slanted letters of its own, so they are slanted as they are drawn. */
    val slants: Boolean,
    /** False for the font that stands in for one that is gone. */
    val found: Boolean,
)

/** One file of a family. */
class FamilyFont(
    val face: FontFace,
    val font: Font,
) {
    val letters: FontLetters by lazy {
        try {
            FontFile.open(BufferBytes(font.buffer)).letters(face.index)
        } catch (_: IOException) {
            FontLetters(IntArray(0))
        }
    }
}

/**
 * The fonts texts are drawn in: those of the app, which [builtIn] names as resources, those of the phone, and the files
 * [addedFile] keeps by the name the font gives itself. The first use of each reads files, so call this off the main thread.
 */
class AndroidFonts(
    private val resources: Resources,
    private val builtIn: (BuiltInFont) -> List<Int>,
    private val addedFile: (name: String) -> String,
) {
    private val families = ConcurrentHashMap<TextFont, List<FamilyFont>>()
    private val sets = ConcurrentHashMap<Setting, SetFont>()

    /** The families of the phone, by name. */
    val phone: Map<String, List<FamilyFont>> by lazy {
        SystemFonts
            .getAvailableFonts()
            // A variable font is listed once for every weight the phone names
            .distinctBy { it.file to it.ttcIndex }
            .mapNotNull(::described)
            .groupBy { it.face.family }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    /** The files of [font], or null when it is gone. */
    fun family(font: TextFont): List<FamilyFont>? {
        families[font]?.let { return it }
        val found =
            when (font) {
                is TextFont.BuiltIn -> builtIn(font.font).mapNotNull { described(Font.Builder(resources, it).build()) }
                is TextFont.Phone -> phone[font.family].orEmpty()
                is TextFont.Added -> added(File(addedFile(font.name)))
            }
        if (found.isEmpty()) return null
        families[font] = found
        return found
    }

    /** What [font] can show, or null when it is gone. */
    fun traits(font: TextFont): FontTraits? = family(font)?.traits()

    fun draws(file: File): Boolean = added(file).isNotEmpty()

    /** Reads an added font again, after its file came or went. */
    fun forget(font: TextFont.Added) {
        families.remove(font)
        sets.keys.removeAll { it.font == font }
    }

    /** The font of [look], or Roboto Flex where it is gone. */
    fun set(look: TextLook): SetFont {
        val setting = Setting(look.font, look.weight, look.width, look.italic)
        sets[setting]?.let { return it }
        val family = family(look.font)
        val made = set(family ?: family(TextFont.StandIn)!!, look, found = family != null)
        // A slider makes one for every step it passes
        if (sets.size >= MAX_SETS) sets.clear()
        sets[setting] = made
        return made
    }

    private fun set(
        family: List<FamilyFont>,
        look: TextLook,
        found: Boolean,
    ): SetFont {
        val weight =
            family
                .traits()
                .weights
                .nearest(look.weight)
        val member = family.minBy { (if (it.face.italic == look.italic) 0 else 10_000) + abs(it.face.weight - weight) }
        val face = member.face
        val settings =
            listOfNotNull(
                face.axis(FontAxis.WEIGHT)?.let { "'${it.tag}' $weight" },
                face.axis(FontAxis.WIDTH)?.let { "'${it.tag}' ${look.width.toFloat().coerceIn(it.min, it.max)}" },
                face.axis(FontAxis.OPTICAL_SIZE)?.let { "'${it.tag}' ${OPTICAL_SIZE.coerceIn(it.min, it.max)}" },
                face.axis(FontAxis.SLANT)?.let { "'${it.tag}' ${if (look.italic) it.min else 0f}" },
                face.axis(FontAxis.ITALIC)?.let { "'${it.tag}' ${if (look.italic) it.max else it.min}" },
            )
        val font =
            Font
                .Builder(member.font)
                .setWeight(weight)
                .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
                .apply { if (settings.isNotEmpty()) setFontVariationSettings(settings.joinToString()) }
                .build()
        val leans = face.italic || face.axis(FontAxis.SLANT) != null || face.axis(FontAxis.ITALIC) != null
        return SetFont(
            typeface =
                Typeface
                    .CustomFallbackBuilder(FontFamily.Builder(font).build())
                    .setStyle(FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
                    .setSystemFallback("sans-serif")
                    .build(),
            slants = look.italic && !leans,
            found = found,
        )
    }

    private fun added(file: File): List<FamilyFont> =
        try {
            if (file.exists()) listOfNotNull(described(Font.Builder(file).build())) else emptyList()
        } catch (_: IOException) {
            emptyList()
        }

    /** Null for a file that does not say what it is. */
    private fun described(font: Font): FamilyFont? =
        try {
            FontFile
                .open(BufferBytes(font.buffer))
                .faces
                .getOrNull(font.ttcIndex)
                ?.let { FamilyFont(it, font) }
        } catch (_: IOException) {
            null
        }

    private data class Setting(
        val font: TextFont,
        val weight: Int,
        val width: Int,
        val italic: Boolean,
    )

    private companion object {
        const val MAX_SETS = 64

        // One for every size, since a text is laid out once and scaled. At 14, Roboto Flex's own, its width hardly changes
        const val OPTICAL_SIZE = 32f
    }
}

/** A font file in memory. */
internal class BufferBytes(
    private val buffer: ByteBuffer,
) : FontBytes {
    override val size: Long get() = buffer.limit().toLong()

    override fun read(
        offset: Long,
        count: Int,
    ): ByteArray {
        val from = buffer.duplicate()
        from.position(offset.toInt())
        return ByteArray(count).also(from::get)
    }
}
