package moe.nikableh.censorka.domain.document

/** The fixed swatches at the start of every colour row, frame 32. The app names them. */
enum class PaletteColour(
    val rgb: Int,
) {
    Black(RedactionStyle.BLACK),
    White(0xFFFFFF),
    Grey(0x6E6B62),
}

/** Picked and custom colours that follow the fixed swatches in the colour row. */
object RecentColours {
    /** Frame 32's row holds three fixed swatches, two recent ones, plus and the eyedropper. */
    const val MAX: Int = 2

    /** Puts [rgb] first, moving it there if it is already recent. A fixed swatch colour is never added. */
    fun add(
        recents: List<Int>,
        rgb: Int,
    ): List<Int> {
        val colour = rgb and RGB_MASK
        if (PaletteColour.entries.any { it.rgb == colour }) return coerce(recents)
        return coerce(listOf(colour) + recents)
    }

    fun coerce(recents: List<Int>): List<Int> =
        recents
            .map { it and RGB_MASK }
            .filter { colour -> PaletteColour.entries.none { it.rgb == colour } }
            .distinct()
            .take(MAX)

    private const val RGB_MASK = 0xFFFFFF
}
