package moe.nikableh.censorka.domain.render

/** Keeps the [areas] a render reads and writes. */
internal class CountingTarget(
    private val pixels: Pixels,
) : PixelTarget by pixels {
    val areas = mutableListOf<PixelRect>()

    override fun read(area: PixelRect): Pixels = pixels.read(area).also { areas += area }

    override fun write(
        area: PixelRect,
        pixels: Pixels,
    ) {
        areas += area
        this.pixels.write(area, pixels)
    }
}
