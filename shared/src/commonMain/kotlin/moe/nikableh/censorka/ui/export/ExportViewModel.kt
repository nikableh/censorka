package moe.nikableh.censorka.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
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
import moe.nikableh.censorka.data.export.ConsentRequest
import moe.nikableh.censorka.data.export.EncodeResult
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.export.ExportFailure
import moe.nikableh.censorka.data.export.ExportFlattener
import moe.nikableh.censorka.data.export.FlattenResult
import moe.nikableh.censorka.data.export.PhotoEncoder
import moe.nikableh.censorka.data.export.PhotoSaver
import moe.nikableh.censorka.data.export.SaveRequest
import moe.nikableh.censorka.data.export.SaveResult
import moe.nikableh.censorka.data.export.SavedLocation
import moe.nikableh.censorka.data.export.SourceAccess
import moe.nikableh.censorka.data.settings.SettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.export.ExportChoices
import moe.nikableh.censorka.domain.export.ExportFormat
import moe.nikableh.censorka.domain.export.ExportQuality
import moe.nikableh.censorka.domain.export.resolve
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.id.IdGenerator
import moe.nikableh.censorka.domain.settings.SaveTarget
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.start.DraftPreview

/**
 * Export, frames 13, 24 to 27, 30 and 47. Saves, shares and copies run in the app scope, so leaving the screen never
 * cuts a write in half. The draft is kept after every export, so editing can go on.
 */
@Inject
class ExportViewModel(
    private val drafts: DraftRepository,
    private val autosaver: Autosaver,
    private val settings: SettingsRepository,
    private val flattener: ExportFlattener,
    private val encoder: PhotoEncoder,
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

    private val load = MutableStateFlow<Load>(Load.NotLoaded)
    private val controls = MutableStateFlow(Controls())

    val uiState: StateFlow<ExportUiState> =
        combine(load.onStart { load() }, autosaver.draft, settings.settings, controls) { load, draft, settings, controls ->
            when {
                load == Load.NotLoaded -> ExportUiState.Loading
                load !is Load.Loaded || draft == null -> ExportUiState.Failed(ExportLoadFailure.DraftNotFound)
                else -> readyState(draft, load.access, settings, controls)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState.Loading)

    // Choices for this image. None of them writes back to Settings.

    fun onFormatSelected(format: ExportFormat) {
        if (ready()?.overwrite != false) return
        autosaver.update { it.copy(export = it.export.copy(format = format)) }
    }

    /** The slider may report many times a second. Only the latest draft is written. */
    fun onQualityChanged(quality: Int) {
        autosaver.update { it.copy(export = it.export.copy(quality = ExportQuality.coerce(quality))) }
    }

    /** The Save to row opens frame 24. Access is asked again, since a grant may have gone since the screen opened. */
    fun onSaveToClicked() {
        if (ready() == null) return
        controls.update { it.copy(dialog = DialogKind.SaveTo) }
        val draft = autosaver.draft.value ?: return
        viewModelScope.launch {
            val access = saver.access(draft.source)
            load.update { if (it is Load.Loaded) Load.Loaded(access) else it }
        }
    }

    /** An unavailable option does nothing, and its reason shows under it. */
    fun onSaveTargetSelected(target: SaveTarget) {
        val dialog = ready()?.dialog as? ExportDialog.SaveTo ?: return
        if (dialog.options
                .firstOrNull { it.target == target }
                ?.availability
                ?.isAvailable != true
        ) {
            return
        }
        autosaver.update { it.copy(export = it.export.copy(saveTarget = target)) }
        controls.update { it.copy(dialog = null) }
    }

    fun onDialogDismissed() {
        controls.update { it.copy(dialog = null) }
    }

    // Save, Share and Copy

    /** Save copy, or Overwrite, which asks first (frame 25). */
    fun onSaveClicked() {
        val ready = ready() ?: return
        if (!ready.save.isAvailable) return
        if (ready.overwrite) {
            controls.update { it.copy(dialog = DialogKind.OverwriteConfirm) }
        } else {
            save()
        }
    }

    fun onOverwriteConfirmed() {
        controls.update { it.copy(dialog = null) }
        if (ready()?.save?.isAvailable == true) save()
    }

    /**
     * The answer from the system consent dialog. Granted writes the same encoded file again. Denied is a message,
     * not a failure, and the original stays as it was.
     */
    fun onConsentResult(granted: Boolean) {
        val pending = controls.value.consent
        if (pending == null) {
            // The process was killed while the dialog showed, and the request went with it, so nothing can be written
            val message =
                if (granted) {
                    UserMessage(MessageKey.SaveFailed, kind = MessageKind.Sticky, reason = ExportFailure.WriteFailed)
                } else {
                    UserMessage(MessageKey.OverwriteNotAllowed)
                }
            controls.update { it.copy(userMessage = message) }
            return
        }
        controls.update { it.copy(consent = null) }
        if (granted) {
            appScope.launch { runJob(ExportWork.Saving) { finishSave(pending.request, pending.exported, afterConsent = true) } }
        } else {
            controls.update { it.copy(working = null, userMessage = UserMessage(MessageKey.OverwriteNotAllowed)) }
            appScope.launch { cache.delete(pending.request.encodedPath) }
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

    fun onReviewTemplateLayersClicked() {
        controls.update { it.copy(editorRequest = EditorRequest.ReviewTemplateLayers) }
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
        val draft = autosaver.load()
        load.value = if (draft == null) Load.Missing else Load.Loaded(saver.access(draft.source))
    }

    private fun save() {
        val ready = ready() ?: return
        val draft = autosaver.draft.value ?: return
        val format = ready.format
        val quality = ready.quality ?: ExportQuality.DEFAULT
        val target = ready.saveTarget
        val name = neutralName(format)
        // A new save replaces an old failure message, since it is the retry frame 30 offers
        controls.update { it.copy(working = ExportWork.Saving, userMessage = null) }
        appScope.launch {
            runJob(ExportWork.Saving) {
                when (val encoded = encode(draft.history.document, format, quality, name)) {
                    is Encoded.Failed -> {
                        fail(MessageKey.SaveFailed, encoded.reason)
                        false
                    }

                    is Encoded.File -> {
                        finishSave(SaveRequest(encoded.path, target, format, name, draft.source), draft.history)
                    }
                }
            }
        }
    }

    /** Hands the request to the saver and puts its result in state. Returns true when consent is now pending. */
    private suspend fun finishSave(
        request: SaveRequest,
        exported: History,
        afterConsent: Boolean = false,
    ): Boolean {
        when (val result = saver.save(request)) {
            is SaveResult.Saved -> {
                saved(request, result.where, savedMessage(request, result.where), MessageKind.Transient, exported)
            }

            is SaveResult.SavedElsewhere -> {
                saved(
                    request,
                    result.where,
                    UserMessage(MessageKey.SavedToAlbumInstead, listOf(result.where.folder ?: ALBUM_FOLDER)),
                    MessageKind.Sticky,
                    exported,
                )
            }

            is SaveResult.NeedsConsent -> {
                // Asking again after a yes would loop, so a second request counts as refused
                if (afterConsent) {
                    cache.delete(request.encodedPath)
                    fail(MessageKey.SaveFailed, ExportFailure.NoWriteAccess)
                } else {
                    controls.update { it.copy(consent = PendingConsent(result.consent, request, exported)) }
                    return true
                }
            }

            is SaveResult.Failed -> {
                cache.delete(request.encodedPath)
                fail(MessageKey.SaveFailed, result.reason)
            }
        }
        return false
    }

    private suspend fun saved(
        request: SaveRequest,
        where: SavedLocation,
        message: UserMessage,
        kind: MessageKind,
        exported: History,
    ) {
        cache.delete(request.encodedPath)
        markExported(exported)
        controls.update {
            it.copy(userMessage = message.copy(kind = kind, action = MessageAction.Open), savedUri = where.uri)
        }
    }

    private fun savedMessage(
        request: SaveRequest,
        where: SavedLocation,
    ): UserMessage =
        when (request.target) {
            SaveTarget.Album -> {
                UserMessage(MessageKey.SavedTo, listOf(where.folder ?: ALBUM_FOLDER))
            }

            SaveTarget.SameFolder -> {
                UserMessage(MessageKey.SavedNextToOriginal, listOf(where.folder ?: ALBUM_FOLDER))
            }

            SaveTarget.Overwrite -> {
                UserMessage(MessageKey.SavedOverOriginal, listOf(request.source.displayName ?: where.uri.substringAfterLast('/')))
            }
        }

    private fun handOff(kind: HandOffKind) {
        val ready = ready() ?: return
        if (!(if (kind == HandOffKind.Share) ready.share else ready.copy).isAvailable) return
        val draft = autosaver.draft.value ?: return
        val format = ready.format
        val quality = ready.quality ?: ExportQuality.DEFAULT
        val work = if (kind == HandOffKind.Share) ExportWork.Sharing else ExportWork.Copying
        controls.update { it.copy(working = work) }
        appScope.launch {
            runJob(work) {
                // Never the source's own name, which could say what the image shows
                when (val encoded = encode(draft.history.document, format, quality, neutralName(format))) {
                    is Encoded.Failed -> {
                        fail(if (kind == HandOffKind.Share) MessageKey.ShareFailed else MessageKey.CopyFailed, encoded.reason)
                    }

                    is Encoded.File -> {
                        controls.update {
                            it.copy(handOff = PendingHandOff(ExportHandOff(kind, encoded.path, format.mimeType), draft.history))
                        }
                    }
                }
                false
            }
        }
    }

    /**
     * Runs one export job and clears [ExportWork] when it ends, unless it left consent pending. A cancelled job shows
     * no message and rethrows, so the app scope sees the cancellation.
     */
    private suspend fun runJob(
        work: ExportWork,
        job: suspend () -> Boolean,
    ) {
        controls.update { it.copy(working = work) }
        var waitsForConsent = false
        try {
            waitsForConsent = job()
        } catch (e: CancellationException) {
            controls.update { it.copy(working = null) }
            throw e
        }
        if (!waitsForConsent) controls.update { it.copy(working = null) }
    }

    private fun fail(
        key: MessageKey,
        reason: ExportFailure,
    ) {
        controls.update { it.copy(userMessage = UserMessage(key, kind = MessageKind.Sticky, reason = reason)) }
    }

    /** Clears the unexported flag only when the image exported is still the current one. */
    private fun markExported(exported: History) {
        autosaver.update { if (it.history == exported) it.copy(hasUnexportedChanges = false) else it }
    }

    private suspend fun encode(
        document: Document,
        format: ExportFormat,
        quality: Int,
        fileName: String,
    ): Encoded {
        val path = cache.newFile(fileName) ?: return Encoded.Failed(ExportFailure.WriteFailed)
        return when (val flattened = flattener.flatten(document, drafts.sourcePath)) {
            is FlattenResult.Failed -> {
                cache.delete(path)
                Encoded.Failed(flattened.reason)
            }

            is FlattenResult.Flattened -> {
                val result = flattened.image.use { encoder.encode(it, format, quality, path) }
                when (result) {
                    EncodeResult.Encoded -> {
                        Encoded.File(path)
                    }

                    is EncodeResult.Failed -> {
                        cache.delete(path)
                        Encoded.Failed(result.reason)
                    }
                }
            }
        }
    }

    private fun neutralName(format: ExportFormat): String = "$stem.${format.extension}"

    private fun readyState(
        draft: Draft,
        access: SourceAccess,
        settings: Settings,
        controls: Controls,
    ): ExportUiState.Ready {
        val source = draft.source
        val choices: ExportChoices = draft.export
        val target = choices.saveTarget ?: settings.saveTarget
        val overwrite = target == SaveTarget.Overwrite
        val sourceFormat = ExportFormat.of(source.mimeType)
        val format = (if (overwrite) sourceFormat else null) ?: choices.format ?: settings.defaultFormat.resolve(source.mimeType)
        val overwriteAvailability =
            when {
                sourceFormat == null -> Availability.Unavailable(UnavailableReason.OverwriteFormatNotWritable)
                source.uri == null -> Availability.Unavailable(UnavailableReason.OverwriteNoSource)
                !access.canOverwrite -> Availability.Unavailable(UnavailableReason.OverwriteNoAccess)
                else -> Availability.Available
            }
        val running = controls.working != null || controls.consent != null || controls.handOff != null
        val action = if (running) Availability.Unavailable(UnavailableReason.ExportRunning) else Availability.Available
        val layers = draft.history.document.layers
        return ExportUiState.Ready(
            preview = DraftPreview(draft.history.document, drafts.sourcePath),
            fileName = if (overwrite) source.displayName else neutralName(format),
            overwrite = overwrite,
            hiddenLayerCount = layers.count { it.hidden },
            reviewLayerCount = layers.count { it.inReview },
            format = format,
            formats = if (overwrite) emptyList() else ExportFormat.entries,
            quality = if (format.hasQuality) choices.quality ?: ExportQuality.DEFAULT else null,
            saveTarget = target,
            sourceMimeType = source.mimeType,
            save = if (overwrite && !overwriteAvailability.isAvailable) overwriteAvailability else action,
            share = action,
            copy = action,
            working = controls.working,
            dialog =
                when (controls.dialog) {
                    null -> {
                        null
                    }

                    DialogKind.SaveTo -> {
                        ExportDialog.SaveTo(
                            listOf(
                                SaveToOption(SaveTarget.Album, Availability.Available, ALBUM_FOLDER),
                                SaveToOption(SaveTarget.SameFolder, Availability.Available, access.folder),
                                SaveToOption(SaveTarget.Overwrite, overwriteAvailability, null),
                            ),
                            target,
                        )
                    }

                    DialogKind.OverwriteConfirm -> {
                        ExportDialog.OverwriteConfirm(source.displayName)
                    }
                },
            pendingConsent = controls.consent?.consent,
            handOff = controls.handOff?.handOff,
            openSaved = controls.openSaved,
            editorRequest = controls.editorRequest,
            userMessage = controls.userMessage,
        )
    }

    private sealed interface Load {
        data object NotLoaded : Load

        data object Missing : Load

        data class Loaded(
            val access: SourceAccess,
        ) : Load
    }

    private sealed interface Encoded {
        data class File(
            val path: String,
        ) : Encoded

        data class Failed(
            val reason: ExportFailure,
        ) : Encoded
    }

    private enum class DialogKind { SaveTo, OverwriteConfirm }

    /** [exported] is the history the file was rendered from, so the flag clears only if nothing changed since. */
    private data class PendingConsent(
        val consent: ConsentRequest,
        val request: SaveRequest,
        val exported: History,
    )

    private data class PendingHandOff(
        val handOff: ExportHandOff,
        val exported: History,
    )

    private data class Controls(
        val working: ExportWork? = null,
        val dialog: DialogKind? = null,
        val consent: PendingConsent? = null,
        val handOff: PendingHandOff? = null,
        /** The history of the latest file in an open share sheet. Not an export that runs, so it blocks nothing. */
        val sharing: History? = null,
        val userMessage: UserMessage? = null,
        /** What Open on the current saved message views. */
        val savedUri: String? = null,
        val openSaved: String? = null,
        val editorRequest: EditorRequest? = null,
    )
}
