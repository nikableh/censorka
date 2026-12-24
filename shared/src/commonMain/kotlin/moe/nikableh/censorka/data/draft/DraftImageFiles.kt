package moe.nikableh.censorka.data.draft

import dev.zacsweers.metro.Inject
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.render.ImageFiles
import moe.nikableh.censorka.platform.AppPaths
import okio.Path.Companion.toPath

/** Added images are in the folder "images" of the draft, each under its id, and go with it. */
@Inject
class DraftImageFiles(
    private val paths: AppPaths,
) : ImageFiles {
    override fun imagePath(id: ImageId): String = (paths.draftDir.toPath() / IMAGES_DIR / id.value).toString()

    private companion object {
        const val IMAGES_DIR = "images"
    }
}
