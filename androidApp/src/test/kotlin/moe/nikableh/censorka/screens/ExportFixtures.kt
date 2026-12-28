package moe.nikableh.censorka.screens

import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.DraftFiles
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.sizeFor
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.metadata.MetadataKind
import moe.nikableh.censorka.ui.export.ExportUiState
import moe.nikableh.censorka.ui.export.MetadataSummary
import moe.nikableh.censorka.ui.export.PreviewImage
import moe.nikableh.censorka.ui.export.ResizeEdit
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/** Frame 13's Export: a JPEG at quality 90 named image-7f3a.jpg, over frame 15's thumbnail document. */
object ExportFixtures {
    val photoSize = ImageSize(3024, 4032)

    /** What the encode gave at [size]. */
    fun result(
        size: ImageSize = photoSize,
        bytes: Long = 3_412_000,
    ) = PreviewImage.Ready("/cache/exports/1/image-7f3a.jpg", size.width, size.height, bytes)

    val photoMetadata = MetadataSummary(setOf(MetadataKind.Location, MetadataKind.Dates, MetadataKind.Camera))

    fun ready(
        hiddenLayerCount: Int = 0,
        save: Availability = Availability.Available,
        metadataRemovedOpen: Boolean = false,
        metadata: MetadataSummary = photoMetadata,
        keepMetadata: Boolean = false,
        userMessage: UserMessage? = null,
        choices: ExportChoices = ExportChoices(),
        resizeDialog: ResizeEdit? = null,
    ) = ExportUiState.Ready(
        preview = DraftPreview(EditorFixtures.restoreDocument, DraftFiles("/draft")),
        fileName = "image-7f3a.jpg",
        imageSize = photoSize,
        size = choices.resize.sizeFor(photoSize, ExportFormat.Jpeg),
        maxKilobytes = choices.maxKilobytes,
        resizeDialog = resizeDialog,
        hiddenLayerCount = hiddenLayerCount,
        format = ExportFormat.Jpeg,
        quality = 90,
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
