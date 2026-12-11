package moe.nikableh.censorka.data.image

import moe.nikableh.censorka.domain.draft.SourceInfo
import okio.Source

/** Reads an image the user opened, pasted or shared. The platform implements it. */
interface SourceImporter {
    /**
     * Opens [uri] for reading. Null when it cannot be read. The facts in [ImportedSource.info] other than the URI are
     * best effort and stay null when the platform does not give them.
     */
    suspend fun open(uri: String): ImportedSource?
}

/** The caller reads [source] to the end and closes it. */
class ImportedSource(
    val info: SourceInfo,
    val source: Source,
)
