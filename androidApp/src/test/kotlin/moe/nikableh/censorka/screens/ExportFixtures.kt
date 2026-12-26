package moe.nikableh.censorka.screens

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.MetadataSummary
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/** Frame 13's Export: a JPEG at quality 90 named image-7f3a.jpg, over frame 15's thumbnail document. */
object ExportFixtures {
    val photoMetadata = MetadataSummary(setOf(MetadataKind.Location, MetadataKind.Dates, MetadataKind.Camera))

    fun ready(
        hiddenLayerCount: Int = 0,
        save: Availability = Availability.Available,
        metadataRemovedOpen: Boolean = false,
        metadata: MetadataSummary = photoMetadata,
        keepMetadata: Boolean = false,
        keepHdr: Boolean = false,
        hdrSwitch: Availability? = null,
        format: ExportFormat = ExportFormat.Jpeg,
        userMessage: UserMessage? = null,
    ) = ExportUiState.Ready(
        preview = DraftPreview(EditorFixtures.restoreDocument, DraftFiles("/draft")),
        fileName = "image-7f3a.${format.extension}",
        hiddenLayerCount = hiddenLayerCount,
        format = format,
        quality = if (format.hasQuality) 90 else null,
        keepHdr = keepHdr,
        hdrSwitch = hdrSwitch,
        metadata = metadata,
        keepMetadata = keepMetadata,
        metadataSwitch =
            if (metadata.kinds.isEmpty()) Availability.Unavailable(UnavailableReason.NoMetadata) else Availability.Available,
        save = save,
        share = Availability.Available,
        copy = Availability.Available,
        home = Availability.Available,
        metadataRemovedOpen = metadataRemovedOpen,
        userMessage = userMessage,
    )
}
