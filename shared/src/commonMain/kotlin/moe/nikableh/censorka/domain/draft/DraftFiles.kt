package moe.nikableh.censorka.domain.draft

import moe.nikableh.censorka.domain.document.ImageId
import okio.Path.Companion.toPath

/** Names one kept draft and its folder. */
data class DraftId(
    val value: String,
)

/** Where the draft in [folder] keeps its copy of the photo and the images added to it. */
data class DraftFiles(
    val folder: String,
) {
    /** The copy of the photo. The file exists only while the draft does. */
    val sourcePath: String get() = (folder.toPath() / "source").toString()

    fun imagePath(id: ImageId): String = (folder.toPath() / "images" / id.value).toString()
}
