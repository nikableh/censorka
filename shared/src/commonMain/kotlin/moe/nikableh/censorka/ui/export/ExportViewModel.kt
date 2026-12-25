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
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.qualityFor
import moe.nikableh.censorka.domain.export.resolveFormat
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Export, frames 13, 26 and 30. Saves, shares and copies run in the app scope, so leaving the screen never
 * cuts a write in half. The draft is kept after every export, so editing can go on.
 */
@AssistedInject
class ExportViewModel(
    @Assisted private val draftId: DraftId,
    drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val encoding: ExportEncoding,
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
            when {
                load == Load.NotLoaded -> ExportUiState.Loading
                load == Load.Missing || draft == null -> ExportUiState.Failed(ExportLoadFailure.DraftNotFound)
                else -> readyState(draft, settings, controls)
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

    fun onMetadataRemovedToggled() {
        controls.update { it.copy(metadataRemovedOpen = !it.metadataRemovedOpen) }
    }

    // Save, Share and Copy

    fun onSaveClicked() {
        val ready = ready() ?: return
        if (!ready.save.isAvailable) return
        val draft = autosaver.current(draftId) ?: return
        val format = ready.format
        val quality = ready.quality ?: ExportQuality.DEFAULT
        val name = neutralName(format)
        // A new save replaces an old failure message, since it is the retry frame 30 offers
        controls.update { it.copy(working = ExportWork.Saving, userMessage = null) }
        appScope.launch {
            runJob(ExportWork.Saving) {
                when (val encoded = encoding.encode(files, draft.history.document, format, quality, name)) {
                    is Encoded.Failed -> fail(MessageKey.SaveFailed, encoded.reason)
                    is Encoded.File -> finishSave(SaveRequest(encoded.path, format, name), draft.history)
                }
            }
        }
    }

    fun onShareClicked() = handOff(HandOffKind.Share)

    fun onCopyClicked() = handOff(HandOffKind.Copy)

    /**
     * The app put the file on the clipboard, opened the share sheet, or could not. Only a file that left the app
     * counts as exported, so an open share sheet waits for [onShareTargetChosen].
     */
    fun onHandOffResult(result: HandOffResult) {
        val pending = controls.value.handOff ?: return
        controls.update { it.copy(handOff = null) }
        when (result) {
            HandOffResult.Delivered -> {
                markExported(pending.exported)
            }

            HandOffResult.ChooserOpened -> {
                controls.update { it.copy(sharing = pending.exported) }
            }

            HandOffResult.Failed -> {
                val key = if (pending.handOff.kind == HandOffKind.Share) MessageKey.ShareFailed else MessageKey.CopyFailed
                controls.update { it.copy(userMessage = UserMessage(key, kind = MessageKind.Sticky)) }
            }
        }
    }

    /** An app was picked in the share sheet, so the shared image has left the app. A closed sheet never calls this. */
    fun onShareTargetChosen() {
        val exported = controls.value.sharing ?: return
        controls.update { it.copy(sharing = null) }
        markExported(exported)
    }

    /** [opened] is false when no app could view the image, which the user is told instead of nothing happening. */
    fun onOpenSavedHandled(opened: Boolean) {
        controls.update {
            it.copy(openSaved = null, userMessage = if (opened) it.userMessage else UserMessage(MessageKey.NothingToOpen))
        }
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
        load.value = if (autosaver.load(draftId) == null) Load.Missing else Load.Loaded
    }

    /** Hands the request to the saver and puts its result in state. */
    private suspend fun finishSave(
        request: SaveRequest,
        exported: History,
    ) {
        val result = saver.save(request)
        cache.delete(request.encodedPath)
        when (result) {
            is SaveResult.Saved -> {
                markExported(exported)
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
        if (!(if (kind == HandOffKind.Share) ready.share else ready.copy).isAvailable) return
        val draft = autosaver.current(draftId) ?: return
        val format = ready.format
        val quality = ready.quality ?: ExportQuality.DEFAULT
        val work = if (kind == HandOffKind.Share) ExportWork.Sharing else ExportWork.Copying
        controls.update { it.copy(working = work) }
        appScope.launch {
            runJob(work) {
                // Never the source's own name, which could say what the image shows
                when (val encoded = encoding.encode(files, draft.history.document, format, quality, neutralName(format))) {
                    is Encoded.Failed -> {
                        fail(if (kind == HandOffKind.Share) MessageKey.ShareFailed else MessageKey.CopyFailed, encoded.reason)
                    }

                    is Encoded.File -> {
                        controls.update {
                            it.copy(handOff = PendingHandOff(ExportHandOff(kind, encoded.path, format.mimeType), draft.history))
                        }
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

    /** Clears the unexported flag only when the image exported is still as it was then. */
    private fun markExported(exported: History) {
        val mark = { draft: Draft -> if (draft.history == exported) draft.copy(hasUnexportedChanges = false) else draft }
        // A save can finish after another image was opened
        if (autosaver.update(draftId, mark) == null) appScope.launch { autosaver.updateLeft(draftId, mark) }
    }

    private fun neutralName(format: ExportFormat): String = "$stem.${format.extension}"

    private fun readyState(
        draft: Draft,
        settings: Settings,
        controls: Controls,
    ): ExportUiState.Ready {
        val choices = draft.export
        val format = choices.resolveFormat(settings.defaultFormat, draft.source.mimeType)
        val running = controls.working != null || controls.handOff != null
        val action = if (running) Availability.Unavailable(UnavailableReason.ExportRunning) else Availability.Available
        val layers = draft.history.document.layers
        return ExportUiState.Ready(
            preview = DraftPreview(draft.history.document, files),
            fileName = neutralName(format),
            hiddenLayerCount = layers.count { it.hidden },
            takenHere = draft.source.takenHere,
            format = format,
            quality = choices.qualityFor(format),
            save = action,
            share = action,
            copy = action,
            metadataRemovedOpen = controls.metadataRemovedOpen,
            working = controls.working,
            handOff = controls.handOff?.handOff,
            openSaved = controls.openSaved,
            editorRequest = controls.editorRequest,
            userMessage = controls.userMessage,
        )
    }

    private enum class Load { NotLoaded, Missing, Loaded }

    /** [exported] is the history the file was rendered from, so the flag clears only if nothing changed since. */
    private data class PendingHandOff(
        val handOff: ExportHandOff,
        val exported: History,
    )

    private data class Controls(
        val working: ExportWork? = null,
        val handOff: PendingHandOff? = null,
        /** The history of the latest file in an open share sheet. Not an export that runs, so it blocks nothing. */
        val sharing: History? = null,
        val userMessage: UserMessage? = null,
        /** What Open on the current saved message views. */
        val savedUri: String? = null,
        val openSaved: String? = null,
        val editorRequest: EditorRequest? = null,
        val metadataRemovedOpen: Boolean = false,
    )
}
