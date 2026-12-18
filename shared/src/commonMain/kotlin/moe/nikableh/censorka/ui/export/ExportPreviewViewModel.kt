package moe.nikableh.censorka.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.export.Encoded
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.qualityFor
import moe.nikableh.censorka.domain.export.resolveFormat
import moe.nikableh.censorka.domain.settings.Settings

/**
 * Export's full screen preview. It lives as long as Export does, so a preview opened again with the same document,
 * format and quality shows the files it already has. Encoding runs only while the preview is open, Result first.
 * Both files sit in the export cache and go when this closes or the image does.
 */
@Inject
class ExportPreviewViewModel(
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val encoding: ExportEncoding,
    private val cache: ExportCache,
    private val appScope: CoroutineScope,
) : ViewModel() {
    /** Null while the preview is closed. */
    private val side = MutableStateFlow<PreviewSide?>(null)
    private val result = MutableStateFlow<Shown?>(null)
    private val original = MutableStateFlow<Shown?>(null)
    private var encodes: Job? = null

    val uiState: StateFlow<ExportPreviewUiState> =
        combine(side, result, original) { side, result, original ->
            if (side == null) {
                ExportPreviewUiState.Closed
            } else {
                ExportPreviewUiState.Open(side, result?.image ?: PreviewImage.Encoding, original?.image ?: PreviewImage.Encoding)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportPreviewUiState.Closed)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun onOpen() {
        if (side.value != null) return
        side.value = PreviewSide.Result
        encodes =
            viewModelScope.launch {
                combine(autosaver.draft, settings.settings) { draft, settings -> draft?.let { requests(it, settings) } }
                    .distinctUntilChanged()
                    .collectLatest { requests ->
                        if (requests == null) return@collectLatest
                        refresh(result, requests.first)
                        refresh(original, requests.second)
                    }
            }
    }

    fun onSideSelected(picked: PreviewSide) {
        if (side.value != null) side.value = picked
    }

    /** Back, Close or a drag down. An encode still running stops, and the next opening starts it again. */
    fun onClose() {
        side.value = null
        encodes?.cancel()
        encodes = null
    }

    override fun onCleared() {
        val paths = listOfNotNull(result.value, original.value).mapNotNull { (it.image as? PreviewImage.Ready)?.path }
        if (paths.isNotEmpty()) appScope.launch { paths.forEach { cache.delete(it) } }
    }

    /** Result is what Save copy writes now. Original drops the layers and keeps the crop and turns, without loss. */
    private fun requests(
        draft: Draft,
        settings: Settings,
    ): Pair<Request, Request> {
        val format = draft.export.resolveFormat(settings.defaultFormat, draft.source.mimeType)
        val quality = draft.export.qualityFor(format) ?: ExportQuality.DEFAULT
        val document = draft.history.document
        return Request(document, format, quality, RESULT) to
            Request(document.copy(layers = emptyList()), ExportFormat.Png, ExportQuality.DEFAULT, ORIGINAL)
    }

    private suspend fun refresh(
        target: MutableStateFlow<Shown?>,
        request: Request,
    ) {
        val shown = target.value
        if (shown?.request == request && shown.image is PreviewImage.Ready) return
        (shown?.image as? PreviewImage.Ready)?.let { cache.delete(it.path) }
        target.value = Shown(request, PreviewImage.Encoding)
        val fileName = "${request.name}.${request.format.extension}"
        val image =
            when (val encoded = encoding.encode(request.document, request.format, request.quality, fileName)) {
                is Encoded.File -> PreviewImage.Ready(encoded.path, encoded.width, encoded.height)
                is Encoded.Failed -> PreviewImage.Failed(encoded.reason)
            }
        target.value = Shown(request, image)
    }

    private data class Request(
        val document: Document,
        val format: ExportFormat,
        val quality: Int,
        val name: String,
    )

    private data class Shown(
        val request: Request,
        val image: PreviewImage,
    )

    private companion object {
        const val RESULT = "preview"
        const val ORIGINAL = "original"
    }
}
