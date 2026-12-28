package moe.nikableh.censorka.domain.render

import kotlin.random.Random

/** 2600 by 1300 pixels of flat patches with hard edges, wide enough for several blur windows. */
internal fun widePatches(): Pixels {
    val opaque = -0x1000000
    val random = Random(9)
    val pixels = Pixels(2600, 1300)
    for (i in pixels.argb.indices) pixels.argb[i] = opaque or (i % pixels.width * 255 / pixels.width)
    repeat(400) {
        val colour = opaque or random.nextInt(0x1000000)
        val left = random.nextInt(pixels.width)
        val top = random.nextInt(pixels.height)
        for (y in top until minOf(pixels.height, top + 60)) {
            pixels.argb.fill(colour, y * pixels.width + left, y * pixels.width + minOf(pixels.width, left + 300))
        }
    }
    return pixels
}
