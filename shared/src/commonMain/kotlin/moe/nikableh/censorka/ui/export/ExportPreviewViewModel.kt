package moe.nikableh.censorka.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.export.Encoded
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.export.EncodeOptions
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.keepsHdr
import moe.nikableh.censorka.domain.export.qualityFor
import moe.nikableh.censorka.domain.export.resolveFormat
import moe.nikableh.censorka.domain.settings.Settings

/**
 * Export's full screen preview. It lives as long as Export does and encodes both files while Export collects its
 * state, Result first, so the preview has them when it opens. A change of format, quality or what is kept drops the old Result at once
 * and encodes the new one once the choice has stayed put for [SETTLE_MILLIS], so a quality drag does not run an encode
 * per step. Both files sit in the export cache and go when this is cleared or the image goes.
 */
@AssistedInject
class ExportPreviewViewModel(
    @Assisted private val draftId: DraftId,
    drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val encoding: ExportEncoding,
    private val cache: ExportCache,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val files = drafts.files(draftId)
    private val open = MutableStateFlow(false)
    private val result = MutableStateFlow<Shown?>(null)
    private val original = MutableStateFlow<Shown?>(null)

    /** Moves when the preview opens on a failed side, so that side encodes again. */
    private val attempt = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val encodes: Flow<Nothing> =
        combine(autosaver.draft(draftId), settings.settings, attempt) { draft, settings, attempt ->
            draft?.let { requests(it, settings) to attempt }
        }.distinctUntilChanged()
            .transformLatest { latest ->
                val (requests, _) = latest ?: return@transformLatest
                val stale =
                    listOf(result to requests.first, original to requests.second).filter { (target, request) ->
                        target.isStale(request)
                    }
                if (stale.isEmpty()) return@transformLatest
                // A first encode or a retry starts at once, a changed choice waits for the drag to stop
                val changed = stale.any { (target, _) -> target.value.let { it != null && it.image !is PreviewImage.Failed } }
                stale.forEach { (target, request) -> target.clear(request) }
                if (changed) delay(SETTLE_MILLIS)
                stale.forEach { (target, request) -> target.encode(request) }
            }

    val uiState: StateFlow<ExportPreviewUiState> =
        merge(
            combine(open, result, original) { open, result, original ->
                ExportPreviewUiState(open, result?.image ?: PreviewImage.Encoding, original?.image ?: PreviewImage.Encoding)
            },
            encodes,
        ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportPreviewUiState())

    fun onOpen() {
        open.value = true
        val failed = listOf(result, original).any { it.value?.image is PreviewImage.Failed }
        if (failed) attempt.value++
    }

    /** Back, Close or a drag down. The files stay, so the next opening shows them at once. */
    fun onClose() {
        open.value = false
    }

    override fun onCleared() {
        val paths = listOfNotNull(result.value, original.value).mapNotNull { (it.image as? PreviewImage.Ready)?.path }
        if (paths.isNotEmpty()) appScope.launch { paths.forEach { cache.delete(it) } }
    }

    /**
     * Result is what Save copy writes now. Original drops the layers, the metadata and HDR and keeps the crop and turns. A PNG source stays
     * lossless, and any other is a photo, whose PNG would take seconds to encode.
     */
    private fun requests(
        draft: Draft,
        settings: Settings,
    ): Pair<Request, Request> {
        val format = draft.export.resolveFormat(settings.defaultFormat, draft.source.mimeType)
        val quality = draft.export.qualityFor(format) ?: ExportQuality.DEFAULT
        val document = draft.history.document
        val originalFormat = if (ExportFormat.of(draft.source.mimeType) == ExportFormat.Png) ExportFormat.Png else ExportFormat.Jpeg
        return Request(document, EncodeOptions(format, quality, draft.export.keepMetadata, draft.export.keepsHdr(format)), RESULT) to
            Request(document.copy(layers = emptyList()), EncodeOptions(originalFormat, ExportQuality.MAX), ORIGINAL)
    }

    private fun MutableStateFlow<Shown?>.isStale(request: Request): Boolean {
        val shown = value
        return shown?.request != request || shown.image !is PreviewImage.Ready
    }

    /** The old file goes before the wait, so an opening never shows a format or quality that has changed since. */
    private suspend fun MutableStateFlow<Shown?>.clear(request: Request) {
        (value?.image as? PreviewImage.Ready)?.let { cache.delete(it.path) }
        value = Shown(request, PreviewImage.Encoding)
    }

    private suspend fun MutableStateFlow<Shown?>.encode(request: Request) {
        val fileName = "${request.name}.${request.options.format.extension}"
        val image =
            when (val encoded = encoding.encode(files, request.document, request.options, fileName)) {
                is Encoded.File -> PreviewImage.Ready(encoded.path, encoded.width, encoded.height)
                is Encoded.Failed -> PreviewImage.Failed(encoded.reason)
            }
        value = Shown(request, image)
    }

    private data class Request(
        val document: Document,
        val options: EncodeOptions,
        val name: String,
    )

    private data class Shown(
        val request: Request,
        val image: PreviewImage,
    )

    internal companion object {
        const val RESULT = "preview"
        const val ORIGINAL = "original"

        /** How long the format and quality stay put before a new Result encodes. */
        const val SETTLE_MILLIS = 300L
    }
}
