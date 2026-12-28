package moe.nikableh.censorka.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.export.ALBUM_FOLDER
import moe.nikableh.censorka.data.export.Encoded
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.export.ExportEncoding
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.ExportMetadata
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.export.fitsWhole
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.export.EncodeOptions
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.encodeOptions
import moe.nikableh.censorka.domain.export.qualityFor
import moe.nikableh.censorka.domain.export.resolveFormat
import moe.nikableh.censorka.domain.export.sizeFor
import moe.nikableh.censorka.domain.geometry.SizeSide
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Export, frames 13, 26 and 30. Saves, shares and copies run in the app scope, so leaving the screen never
 * cuts a write in half. An export changes nothing in the draft, so editing can go on.
 */
@AssistedInject
class ExportViewModel(
    @Assisted private val draftId: DraftId,
    drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val encoding: ExportEncoding,
    private val metadata: ExportMetadata,
    private val saver: PhotoSaver,
    private val cache: ExportCache,
    private val appScope: CoroutineScope,
    ids: IdGenerator,
) : ViewModel() {
    /** "image-7f3a", once per screen, so the name shown is the name saved. */
    private val stem: String =
        "image-" +
            ids
                .newId()
                .filter { it.isLetterOrDigit() }
                .lowercase()
                .takeLast(4)
                .padStart(4, '0')

    private val files = drafts.files(draftId)
    private val load = MutableStateFlow<Load>(Load.NotLoaded)
    private val controls = MutableStateFlow(Controls())

    val uiState: StateFlow<ExportUiState> =
        combine(load.onStart { load() }, autosaver.draft(draftId), settings.settings, controls) { load, draft, settings, controls ->
            // Home may have deleted the draft, and Export is drawn as it was until the app has left it
            val shown = draft ?: controls.leaving
            when {
                load == Load.NotLoaded -> ExportUiState.Loading
                load !is Load.Loaded || shown == null -> ExportUiState.Failed(ExportLoadFailure.DraftNotFound)
                else -> readyState(shown, load.metadata, settings, controls)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState.Loading)

    // Choices for this image. None of them writes back to Settings.

    fun onFormatSelected(format: ExportFormat) {
        autosaver.update(draftId) { it.copy(export = it.export.copy(format = format)) }
    }

    /** The slider may report many times a second. Only the latest draft is written. */
    fun onQualityChanged(quality: Int) {
        autosaver.update(draftId) { it.copy(export = it.export.copy(quality = ExportQuality.coerce(quality))) }
    }

    fun onKeepMetadataChanged(keep: Boolean) {
        if (ready()?.metadataSwitch?.isAvailable != true) return
        autosaver.update(draftId) { it.copy(export = it.export.copy(keepMetadata = keep)) }
    }

    // Resize

    fun onResizeClicked() {
        val ready = ready() ?: return
        val choices = autosaver.current(draftId)?.export ?: return
        controls.update { it.copy(resizeDialog = ResizeEdit.of(choices, ready.imageSize, ready.format)) }
    }

    fun onResizePercentTyped(text: String) = editResize { it.percentTyped(text) }

    fun onResizeSideTyped(
        side: SizeSide,
        text: String,
    ) = editResize { it.sideTyped(side, text) }

    fun onResizeRatioKept(keep: Boolean) = editResize { it.keepingRatio(keep) }

    fun onFileLimitChanged(limit: Boolean) = editResize { it.limiting(limit) }

    fun onFileLimitTyped(text: String) = editResize { it.kilobytesTyped(text) }

    /** Puts the image's own size into the fields. Set applies it, as any other. */
    fun onOriginalSizeClicked() = editResize { it.original() }

    fun onResizeConfirmed() {
        val dialog = controls.value.resizeDialog ?: return
        if (!dialog.confirm.isAvailable) return
        // Not a size to keep, so a later crop leaves the image at its own
        val resize = dialog.resize.takeIf { dialog.size != dialog.image }
        autosaver.update(draftId) { it.copy(export = it.export.copy(resize = resize, maxKilobytes = dialog.maxKilobytes)) }
        onResizeDismissed()
    }

    fun onResizeDismissed() {
        controls.update { it.copy(resizeDialog = null) }
    }

    private fun editResize(change: (ResizeEdit) -> ResizeEdit) {
        controls.update { it.copy(resizeDialog = it.resizeDialog?.let(change)) }
    }

    fun onMetadataRemovedToggled() {
        controls.update { it.copy(metadataRemovedOpen = !it.metadataRemovedOpen) }
    }

    // Save, Share and Copy

    fun onSaveClicked() {
        val ready = ready() ?: return
        if (!ready.save.isAvailable || controls.value.leaving != null) return
        val draft = autosaver.current(draftId) ?: return
        val name = neutralName(ready.format)
        // A new save replaces an old failure message, since it is the retry frame 30 offers
        controls.update { it.copy(working = ExportWork.Saving, userMessage = null) }
        appScope.launch {
            runJob(ExportWork.Saving) {
                when (val encoded = encoding.encode(files, draft.history.document, draft.encodeOptions(ready), name)) {
                    is Encoded.Failed -> fail(MessageKey.SaveFailed, encoded.reason)
                    is Encoded.File -> finishSave(SaveRequest(encoded.path, ready.format, name))
                }
            }
        }
    }

    fun onShareClicked() = handOff(HandOffKind.Share)

    fun onCopyClicked() = handOff(HandOffKind.Copy)

    /** The app put the file on the clipboard or opened the share sheet, or [taken] is false and it could not. */
    fun onHandOffResult(taken: Boolean) {
        val pending = controls.value.handOff ?: return
        val key = if (pending.kind == HandOffKind.Share) MessageKey.ShareFailed else MessageKey.CopyFailed
        controls.update {
            it.copy(handOff = null, userMessage = if (taken) it.userMessage else UserMessage(key, kind = MessageKind.Sticky))
        }
    }

    /** [opened] is false when no app could view the image, which the user is told instead of nothing happening. */
    fun onOpenSavedHandled(opened: Boolean) {
        controls.update {
            it.copy(openSaved = null, userMessage = if (opened) it.userMessage else UserMessage(MessageKey.NothingToOpen))
        }
    }

    // Home

    /**
     * Leaves the image for the start screen, as back from the editor does, so [Autosaver.leave] decides whether the
     * draft stays. Export does it itself, since the editor under it is not on screen and would show on the way if it
     * had to. It never asks. A delete that fails says so and Export stays.
     */
    fun onHomeClicked() {
        val ready = ready() ?: return
        if (!ready.home.isAvailable || controls.value.leaving != null) return
        val draft = autosaver.current(draftId) ?: return
        controls.update { it.copy(leaving = draft) }
        viewModelScope.launch {
            if (autosaver.leave(draftId)) {
                controls.update { it.copy(goHome = true) }
            } else {
                controls.update {
                    it.copy(leaving = null, userMessage = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky))
                }
            }
        }
    }

    fun onHomeHandled() {
        controls.update { it.copy(goHome = false) }
    }

    // Warnings

    fun onShowHiddenLayersClicked() {
        controls.update { it.copy(editorRequest = EditorRequest.ShowHiddenLayers) }
    }

    fun onEditorRequestHandled() {
        controls.update { it.copy(editorRequest = null) }
    }

    // Messages

    fun onUserMessageShown() {
        controls.update { it.copy(userMessage = null) }
    }

    /** Open on a saved message views the file. It clears the message itself. */
    fun onUserMessageActionClicked() {
        val current = controls.value
        if (current.userMessage?.action != MessageAction.Open) return
        controls.update { it.copy(userMessage = null, openSaved = current.savedUri) }
    }

    private fun ready(): ExportUiState.Ready? = uiState.value as? ExportUiState.Ready

    private suspend fun load() {
        if (load.value != Load.NotLoaded) return
        val draft = autosaver.load(draftId)
        load.value = if (draft == null) Load.Missing else Load.Loaded(summary(draft))
    }

    /** Of what a copy would carry. A source that cannot be read has nothing to keep, and the export itself says why. */
    private suspend fun summary(draft: Draft): MetadataSummary {
        val source = metadata.read(files) ?: return MetadataSummary()
        val kept = source.forCopy(draft.history.document.imageSize)
        return MetadataSummary(kept.kinds, source.locationHidden, ExportFormat.entries.filterNot(kept::fitsWhole).toSet())
    }

    /** Hands the request to the saver and puts its result in state. */
    private suspend fun finishSave(request: SaveRequest) {
        val result = saver.save(request)
        cache.delete(request.encodedPath)
        when (result) {
            is SaveResult.Saved -> {
                val message = UserMessage(MessageKey.SavedTo, listOf(ALBUM_FOLDER), action = MessageAction.Open)
                controls.update { it.copy(userMessage = message, savedUri = result.uri) }
            }

            is SaveResult.Failed -> {
                fail(MessageKey.SaveFailed, result.reason)
            }
        }
    }

    private fun handOff(kind: HandOffKind) {
        val ready = ready() ?: return
        if (!(if (kind == HandOffKind.Share) ready.share else ready.copy).isAvailable || controls.value.leaving != null) return
        val draft = autosaver.current(draftId) ?: return
        val format = ready.format
        val work = if (kind == HandOffKind.Share) ExportWork.Sharing else ExportWork.Copying
        controls.update { it.copy(working = work) }
        appScope.launch {
            runJob(work) {
                // Never the source's own name, which could say what the image shows
                when (val encoded = encoding.encode(files, draft.history.document, draft.encodeOptions(ready), neutralName(format))) {
                    is Encoded.Failed -> {
                        fail(if (kind == HandOffKind.Share) MessageKey.ShareFailed else MessageKey.CopyFailed, encoded.reason)
                    }

                    is Encoded.File -> {
                        controls.update { it.copy(handOff = ExportHandOff(kind, encoded.path, format.mimeType)) }
                    }
                }
            }
        }
    }

    /**
     * Runs one export job and clears [ExportWork] when it ends. A cancelled job shows no message and rethrows, so the
     * app scope sees the cancellation.
     */
    private suspend fun runJob(
        work: ExportWork,
        job: suspend () -> Unit,
    ) {
        controls.update { it.copy(working = work) }
        try {
            job()
        } finally {
            controls.update { it.copy(working = null) }
        }
    }

    private fun fail(
        key: MessageKey,
        reason: ExportFailure,
    ) {
        controls.update { it.copy(userMessage = UserMessage(key, kind = MessageKind.Sticky, reason = reason)) }
    }

    private fun Draft.encodeOptions(ready: ExportUiState.Ready): EncodeOptions =
        export.copy(keepMetadata = ready.keepMetadata).encodeOptions(ready.format, history.document.outputSize)

    private fun neutralName(format: ExportFormat): String = "$stem.${format.extension}"

    private fun readyState(
        draft: Draft,
        metadata: MetadataSummary,
        settings: Settings,
        controls: Controls,
    ): ExportUiState.Ready {
        val choices = draft.export
        val format = choices.resolveFormat(settings.defaultFormat, draft.source.mimeType)
        val running = controls.working != null || controls.handOff != null
        val action = if (running) Availability.Unavailable(UnavailableReason.ExportRunning) else Availability.Available
        val document = draft.history.document
        val imageSize = document.outputSize
        return ExportUiState.Ready(
            preview = DraftPreview(document, files),
            fileName = neutralName(format),
            hiddenLayerCount = document.layers.count { it.hidden },
            format = format,
            quality = choices.qualityFor(format),
            imageSize = imageSize,
            size = choices.resize.sizeFor(imageSize, format),
            maxKilobytes = choices.maxKilobytes,
            resizeDialog = controls.resizeDialog,
            metadata = metadata,
            keepMetadata = choices.keepMetadata && metadata.kinds.isNotEmpty(),
            metadataSwitch =
                if (metadata.kinds.isEmpty()) Availability.Unavailable(UnavailableReason.NoMetadata) else Availability.Available,
            save = action,
            share = action,
            copy = action,
            home = action,
            metadataRemovedOpen = controls.metadataRemovedOpen,
            working = controls.working,
            handOff = controls.handOff,
            openSaved = controls.openSaved,
            editorRequest = controls.editorRequest,
            goHome = controls.goHome,
            userMessage = controls.userMessage,
        )
    }

    private sealed interface Load {
        data object NotLoaded : Load

        data object Missing : Load

        data class Loaded(
            val metadata: MetadataSummary,
        ) : Load
    }

    private data class Controls(
        val working: ExportWork? = null,
        val handOff: ExportHandOff? = null,
        val userMessage: UserMessage? = null,
        /** What Open on the current saved message views. */
        val savedUri: String? = null,
        val openSaved: String? = null,
        val editorRequest: EditorRequest? = null,
        val metadataRemovedOpen: Boolean = false,
        val resizeDialog: ResizeEdit? = null,
        /** The draft as Home found it. Set while Home leaves the image and from then on, so nothing else starts. */
        val leaving: Draft? = null,
        val goHome: Boolean = false,
    )
}
