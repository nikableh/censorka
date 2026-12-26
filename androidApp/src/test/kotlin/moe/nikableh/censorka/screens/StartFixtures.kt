package moe.nikableh.censorka.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.ui.start.DraftPreview
import moe.nikableh.censorka.ui.start.DraftRow
import java.time.LocalDateTime
import java.time.ZoneId

/** Drafts for the start screen, saved at set times before [NOW], which is noon in any time zone. */
object StartFixtures {
    val NOW: Long =
        LocalDateTime
            .of(2026, 12, 25, 12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    private const val LANDSCAPE = "landscape"

    fun draft(
        id: String,
        ago: Long = 5 * MINUTE,
        layers: Int = 3,
        takenHere: Boolean = false,
        document: Document = EditorFixtures.restoreDocument,
    ) = DraftRow.Restorable(DraftId(id), NOW - ago, layers, DraftPreview(document, DraftFiles(id)), takenHere)

    val one: List<DraftRow> = listOf(draft("receipt"))
    val photo: List<DraftRow> = listOf(draft("receipt", takenHere = true))
    val several: List<DraftRow> =
        listOf(
            draft("receipt", ago = 0),
            draft(LANDSCAPE, ago = 2 * HOUR, layers = 1, takenHere = true),
            DraftRow.Damaged(DraftId("damaged")),
            draft("old", ago = 20 * DAY, layers = 12),
        )
    val many: List<DraftRow> = List(12) { draft("$it", ago = it * 7 * HOUR, layers = it) }

    @Composable
    fun thumbnail(preview: DraftPreview): ImageBitmap =
        remember(preview) {
            if (preview.files == DraftFiles(LANDSCAPE)) {
                EditorFixtures.landscape().asImageBitmap()
            } else {
                EditorFixtures.thumbnail(preview.document)
            }
        }
}
