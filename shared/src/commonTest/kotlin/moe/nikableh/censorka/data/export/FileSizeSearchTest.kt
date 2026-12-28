package moe.nikableh.censorka.data.export

import kotlinx.coroutines.test.runTest
import moe.nikableh.censorka.domain.export.pixels
import moe.nikableh.censorka.domain.geometry.ImageSize
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FileSizeSearchTest {
    private val photo = ImageSize(3024, 4032)
    private val tries = mutableListOf<ImageSize>()

    private suspend fun search(
        limit: Long,
        largest: ImageSize = photo,
        length: (ImageSize) -> Long,
    ): Encoded {
        tries.clear()
        return encodeWithin(limit, largest) { size ->
            tries += size
            Encoded.File("image.jpg", size.width, size.height, length(size))
        }
    }

    @Test
    fun aFileThatFitsIsWrittenOnce() =
        runTest {
            assertEquals(photo.width, assertIs<Encoded.File>(search(500_000) { 500_000 }).width)
            assertEquals(1, tries.size)
        }

    /** Files that grow as photos, screenshots and noise do, down to small limits. */
    @Test
    fun theResultFitsAndIsTheLastFileWritten() =
        runTest {
            for (power in listOf(0.5, 0.7, 0.85, 1.0, 1.1)) {
                for (limit in listOf(2_000_000L, 500_000L, 100_000L, 20_000L)) {
                    val scale = 4_000_000 / photo.pixels.toDouble().pow(power)
                    val file = assertIs<Encoded.File>(search(limit) { 700 + (scale * it.pixels.toDouble().pow(power)).toLong() })
                    val case = "power $power, limit $limit, ${file.bytes} bytes after ${tries.size} tries"
                    assertTrue(file.bytes in limit * 8 / 10..limit, case)
                    assertEquals(tries.last(), ImageSize(file.width, file.height), case)
                    assertTrue(tries.size <= 8, case)
                }
            }
        }

    /** A resized screenshot can take more bytes than the sharp one it was made from. */
    @Test
    fun aFileThatGrowsAtFirstStillEndsUnderTheLimit() =
        runTest {
            val file = search(300_000) { if (it == photo) 400_000 else 900_000 * it.pixels / photo.pixels }
            assertTrue(assertIs<Encoded.File>(file).bytes in 240_000..300_000)
        }

    @Test
    fun aLimitThatNothingFitsIsAFailureAfterAFewTries() =
        runTest {
            assertEquals(Encoded.Failed(ExportFailure.OverFileLimit), search(1_000) { 5_000 })
            assertTrue(tries.size < 40, "${tries.size}")
            assertEquals(ImageSize(1, 1), tries.last())
            search(1_000, ImageSize(1, 9_000)) { 5_000 }
            assertEquals(ImageSize(1, 1), tries.last())
        }

    @Test
    fun aFailedEncodeEndsTheSearch() =
        runTest {
            val failed = Encoded.Failed(ExportFailure.StorageFull)
            assertEquals(failed, encodeWithin(1_000, photo) { failed })
        }
}
