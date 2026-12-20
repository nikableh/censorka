package moe.nikableh.censorka.screens

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/** Frame 13's Export: a JPEG at quality 90 named image-7f3a.jpg, over frame 15's thumbnail document. */
object ExportFixtures {
    fun ready(
        hiddenLayerCount: Int = 0,
        reviewLayerCount: Int = 0,
        save: Availability = Availability.Available,
        metadataRemovedOpen: Boolean = false,
        userMessage: UserMessage? = null,
    ) = ExportUiState.Ready(
        preview = DraftPreview(EditorFixtures.restoreDocument, "/draft/source"),
        fileName = "image-7f3a.jpg",
        hiddenLayerCount = hiddenLayerCount,
        reviewLayerCount = reviewLayerCount,
        format = ExportFormat.Jpeg,
        quality = 90,
        save = save,
        share = Availability.Available,
        copy = Availability.Available,
        metadataRemovedOpen = metadataRemovedOpen,
        userMessage = userMessage,
    )
}
