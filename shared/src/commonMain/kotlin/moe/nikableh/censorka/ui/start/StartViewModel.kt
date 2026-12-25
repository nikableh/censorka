package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.crash.CrashReportRepository
import moe.nikableh.censorka.data.crash.ProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.data.image.OpenFailure
import moe.nikableh.censorka.data.image.OpenResult
import moe.nikableh.censorka.data.image.PhotoCaptures
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import moe.nikableh.censorka.ui.message.toMessageKey

@AssistedInject
class StartViewModel(
    @Assisted savedState: SavedStateHandle,
    private val drafts: DraftRepository,
    private val opener: ImageOpener,
    private val autosaver: Autosaver,
    private val crashReports: CrashReportRepository,
    private val exportCache: ExportCache,
    private val captures: PhotoCaptures,
    private val processExits: ProcessExits,
) : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)
    private val hasCameraApp = MutableStateFlow(false)
    private val refused = MutableStateFlow<UnavailableReason?>(null)
    private val request = MutableStateFlow<StartRequest?>(null)

    // What waits for an answer to "Delete this photo?"
    private val asking = MutableStateFlow<Step?>(null)
    private val userMessage = MutableStateFlow<UserMessage?>(null)
    private val opening = MutableStateFlow<Opening>(Opening.Idle)

    // The draft of an image opened from here is the editor's, so its card waits until this screen is shown again
    private val openedDraftHidden = MutableStateFlow(false)
    private val crashShare = MutableStateFlow<String?>(null)

    // A share, or an image picked or pasted, that waits for an answer in the sheet. Saved state comes back with the
    // task, as a share's read grant does, so a restore from Recents shows the sheet again
    private val pendingImage = savedState.getMutableStateFlow<String?>(PENDING_IMAGE, null)

    // The names of a photo the camera app has yet to give back, and of one it gave back that no draft holds yet.
    // Android may kill this process while the camera is open, and both have to outlive that
    private val awaitedPhoto = savedState.getMutableStateFlow<String?>(AWAITED_PHOTO, null)
    private val arrivedPhoto = savedState.getMutableStateFlow<String?>(ARRIVED_PHOTO, null)

    // The arrived photo waits in the sheet for an answer. Without this it counts as one that failed to open
    private val photoWaits = savedState.getMutableStateFlow(PHOTO_WAITS, false)
    private var startChecked = false

    val uiState: StateFlow<StartUiState> =
        combine(
            // An image waits with the card, so its sheet never shows without the draft it would replace
            combine(draftCard(), pendingImage, arrivedPhoto, photoWaits, openedDraftHidden) { card, pending, photo, photoWaits, hidden ->
                if (hidden) Waiting() else Waiting(card, pending, photo, photoWaits)
            },
            combine(clipboardHasImage, hasCameraApp, ::Pair),
            combine(userMessage, refused, asking, request, ::Prompts),
            opening,
            combine(crashReports.latest, crashShare, ::Pair),
        ) { waiting, (hasImage, hasCamera), prompts, opening, (crash, crashShare) ->
            val openImage =
                if (opening == Opening.Running) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available
            // Both step aside for "Delete this photo?" and are back after Keep photo
            val settled = opening == Opening.Idle && prompts.asking == null
            val photoFailed = waiting.photo != null && !waiting.photoWaits && settled
            StartUiState(
                pasteImage =
                    when {
                        !openImage.isAvailable -> openImage
                        hasImage -> Availability.Available
                        else -> Availability.Unavailable(UnavailableReason.ClipboardHasNoImage)
                    },
                takePhoto = openImage.takeIf { hasCamera },
                refused = prompts.refused,
                request = prompts.request,
                deletePhotoAsked = prompts.asking != null,
                draftCard = waiting.card,
                waitingImage = waiting.image().takeIf { settled },
                userMessage = prompts.message ?: if (photoFailed) PHOTO_NOT_OPENED else null,
                openImage = openImage,
                openEditor = (opening as? Opening.Done)?.draft,
                crashCard = crash != null,
                shareCrashReport = crashShare,
            )
        }.onStart { startChecks() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

    /** The app opens the picker once [StartUiState.request] says so. */
    fun onOpenImageClicked() = begin(Step.OpenImage)

    fun onPasteImageClicked() = if (clipboardHasImage.value) begin(Step.PasteImage) else onClipboardImageMissing()

    fun onTakePhotoClicked() = begin(Step.TakePhoto)

    /**
     * Every button that would let the draft go passes here. A photo taken from Censorka may exist nowhere else, so
     * the user is asked first, before the picker or the camera opens.
     */
    private fun begin(step: Step) {
        if (opening.value != Opening.Idle) return
        viewModelScope.launch {
            val taken = keptDraft()?.source?.takenHere == true
            // Discard deletes the draft alone, the others leave no way back to a photo that did not open either
            val photoGoes = taken || (step != Step.DiscardDraft && arrivedPhoto.value != null)
            if (photoGoes) asking.value = step else run(step)
        }
    }

    /**
     * Delete in "Delete this photo?". For a way in the photo goes only once another image is there to replace it, so
     * closing the picker or the camera keeps it.
     */
    fun onDeletePhotoConfirmed() {
        val step = asking.value ?: return
        asking.value = null
        viewModelScope.launch { run(step) }
    }

    fun onDeletePhotoDismissed() {
        asking.value = null
    }

    private suspend fun run(step: Step) {
        when (step) {
            Step.OpenImage -> request.value = StartRequest.PickImage
            Step.PasteImage -> request.value = StartRequest.PasteImage
            Step.TakePhoto -> requestPhoto()
            Step.DiscardDraft -> discardDraft()
            Step.DropArrivedPhoto -> dropArrivedPhoto()
        }
    }

    private suspend fun requestPhoto() {
        val photo = captures.newPhoto()
        if (photo == null) {
            refused.value = UnavailableReason.CameraNotOpened
            return
        }
        // A second tap before the camera opens
        if (request.value != null) return
        val lost = awaitedPhoto.value
        awaitedPhoto.value = photo
        request.value = StartRequest.TakePhoto(captures.uriOf(photo))
        lost?.let { captures.delete(it) }
    }

    fun onRequestHandled() {
        request.value = null
    }

    /**
     * The camera app closed. It leaves [taken] false when the user backed out, and then nothing changes. The photo does
     * not replace a draft with unexported changes on its own. It waits in the waiting image sheet, as a share does.
     */
    fun onPhotoReturned(taken: Boolean) {
        val photo = awaitedPhoto.value ?: return
        viewModelScope.launch {
            if (!taken || !captures.isWritten(photo)) {
                awaitedPhoto.compareAndSet(photo, null)
                captures.delete(photo)
                if (taken) userMessage.value = UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky)
                return@launch
            }
            val replaced = arrivedPhoto.value
            photoWaits.value = draftNeedsAnswer()
            arrivedPhoto.value = photo
            awaitedPhoto.compareAndSet(photo, null)
            if (!photoWaits.value) openArrivedPhoto()
            replaced?.let { captures.delete(it) }
        }
    }

    /** No camera app took the request. */
    fun onCameraMissing() {
        refused.value = UnavailableReason.CameraNotOpened
        val photo = awaitedPhoto.value ?: return
        awaitedPhoto.value = null
        viewModelScope.launch { captures.delete(photo) }
    }

    /** Try again on a photo that could not be opened. */
    fun onUserMessageAction() = openArrivedPhoto()

    private fun openArrivedPhoto() {
        val photo = arrivedPhoto.value ?: return
        open(captures.uriOf(photo), From.Camera)
        // Only now, or the photo would count as failed until the opening starts
        photoWaits.value = false
    }

    private suspend fun dropArrivedPhoto() {
        val photo = arrivedPhoto.value ?: return
        arrivedPhoto.value = null
        captures.delete(photo)
    }

    fun onCameraAppChanged(hasCameraApp: Boolean) {
        this.hasCameraApp.value = hasCameraApp
    }

    /**
     * Open image and Paste end here with a content URI. The image waits in the waiting image sheet when a draft with
     * unexported changes is there. Otherwise the editor opens once its copy is saved.
     */
    fun onImageChosen(uri: String) {
        viewModelScope.launch {
            if (draftNeedsAnswer()) {
                // The user let a photo that did not open go before the picker opened
                dropArrivedPhoto()
                pendingImage.value = uri
            } else {
                open(uri, From.StartScreen)
            }
        }
    }

    /** Whether the sheet asks before the draft goes. One with a photo from here was asked about in [begin]. */
    private suspend fun draftNeedsAnswer(): Boolean {
        val draft = keptDraft() ?: return false
        return draft.hasUnexportedChanges && !draft.source.takenHere
    }

    /**
     * A share, an edit request from another app, or a pick or paste from a launcher shortcut. None of them passed
     * [begin], so any draft with unexported changes makes the image wait in the waiting image sheet. The draft in memory
     * is read first, since the file can lag behind it. A share that comes while another image opens follows it, as that
     * image has no edits yet. A second share takes the place of the first.
     */
    fun onImageShared(uri: String) {
        pendingImage.value = uri
        viewModelScope.launch {
            val waits = keptDraft()?.hasUnexportedChanges == true
            if (!waits && pendingImage.value == uri) open(uri, From.Pending)
        }
    }

    /** Replace in the sheet, or Open when no draft is left. It discards the draft. */
    fun onWaitingImageOpenClicked() {
        if (photoInSheet()) openArrivedPhoto() else pendingImage.value?.let { open(it, From.Pending) }
    }

    /**
     * Swiping the sheet away, back or Not now, the only ways a waiting image goes without being opened. A photo may be
     * the only copy, so it asks first.
     */
    fun onWaitingImageDismissed() {
        if (photoInSheet()) asking.value = Step.DropArrivedPhoto else pendingImage.value = null
    }

    // The photo comes before any other image, as in Waiting.image
    private fun photoInSheet(): Boolean = arrivedPhoto.value != null && photoWaits.value

    private fun open(
        uri: String,
        from: From,
    ) {
        // Every way in is unavailable meanwhile, and the state says why. A share opens once this one is done
        if (opening.value == Opening.Running) return
        opening.value = Opening.Running
        openedDraftHidden.value = true
        viewModelScope.launch {
            val result = opener.open(uri, takenHere = from == From.Camera)
            // A draft that could not be deleted can be retried, an image that does not read cannot
            val keepsPending = result is OpenResult.Failed && result.reason == OpenFailure.DraftNotDeleted
            if (from == From.Pending && !keepsPending) pendingImage.compareAndSet(uri, null)
            when (result) {
                is OpenResult.Opened -> {
                    // The draft has its copy of the photo, or the user let the photo go for this image
                    if (from != From.Pending) dropArrivedPhoto()
                    val next = pendingImage.value
                    opening.value = if (next == null) Opening.Done(result.id) else Opening.Idle
                    when {
                        next == null -> {}

                        // It would replace a photo that may be the only copy, so it waits in its sheet
                        from == From.Camera -> {
                            openedDraftHidden.value = false
                        }

                        else -> {
                            open(next, From.Pending)
                        }
                    }
                }

                is OpenResult.Failed -> {
                    opening.value = Opening.Idle
                    openedDraftHidden.value = false
                    // A photo stays as arrivedPhoto, which brings its own message with Try again
                    if (from != From.Camera) {
                        userMessage.value = UserMessage(result.reason.toMessageKey(), kind = MessageKind.Sticky)
                    }
                }
            }
        }
    }

    /**
     * Paste found no image URI in the clipboard. The button takes the tap while it is greyed, and the launcher shortcut
     * runs whatever the clipboard holds.
     */
    fun onClipboardImageMissing() {
        refused.value = UnavailableReason.ClipboardHasNoImage
    }

    fun onRefusalShown() {
        refused.value = null
    }

    fun onRestoreClicked() {
        viewModelScope.launch {
            val draft = keptId() ?: return@launch
            if (opening.value == Opening.Idle) opening.value = Opening.Done(draft)
        }
    }

    fun onEditorOpened() {
        if (opening.value is Opening.Done) opening.value = Opening.Idle
    }

    /**
     * The screen comes into view: when it first shows, on back, and as soon as a back gesture starts to uncover it. The
     * card of an image opened from here shows only from then on, so it never flashes while the editor opens over it.
     */
    fun onShown() {
        if (opening.value == Opening.Idle) openedDraftHidden.value = false
    }

    fun onClipboardChanged(hasImage: Boolean) {
        clipboardHasImage.value = hasImage
    }

    fun onDiscardDraftClicked() = begin(Step.DiscardDraft)

    private suspend fun discardDraft() {
        val draft = keptId() ?: return
        if (!autosaver.discard(draft)) userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
    }

    fun onDismissDamagedDraftClicked() {
        viewModelScope.launch {
            val damaged = drafts.drafts.first().filterIsInstance<StoredDraft.Damaged>()
            if (!damaged.all { drafts.discard(it.id) }) {
                userMessage.value =
                    UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
            }
        }
    }

    /** Share report on frame 28. The app opens the share sheet with [StartUiState.shareCrashReport] as plain text. */
    fun onShareCrashReportClicked() {
        viewModelScope.launch { crashShare.value = crashReports.latest.first()?.text }
    }

    /** The share sheet opened, or could not. Either way the report stays, since the sheet may close with no app picked. */
    fun onCrashReportShareHandled() {
        crashShare.value = null
    }

    /** An app was picked in the share sheet, so the report has done its job and goes. */
    fun onCrashReportShareTargetChosen() = dismissCrashReport()

    /** Not now on frame 28. The report goes until the next crash. */
    fun onCrashReportDismissed() = dismissCrashReport()

    private fun dismissCrashReport() {
        viewModelScope.launch {
            if (!crashReports.dismiss()) userMessage.value = UserMessage(MessageKey.CrashReportNotDeleted, kind = MessageKind.Sticky)
        }
    }

    /**
     * Files Share and Copy handed out belong to an image that is closed by now, or to the last process. So does a
     * photo that saved state does not know. The camera app's write can start this process before its result is in, but
     * saved state is back by the time this runs. A native crash or a hang of the last process never reached the
     * exception handler, so its report is written here. Once per process, since Start is the first screen.
     */
    private suspend fun startChecks() {
        if (startChecked) return
        startChecked = true
        exportCache.clear()
        captures.deleteLeftovers(keep = setOfNotNull(awaitedPhoto.value, arrivedPhoto.value))
        // A report that could not be written has nothing the user could do about it
        processExits.unseenReport()?.let { crashReports.save(it) }
    }

    /** A photo that did not open is the last thing to go from here, so dismissing its message asks. */
    fun onUserMessageShown() {
        when {
            userMessage.value != null -> userMessage.value = null
            arrivedPhoto.value != null -> asking.value = Step.DropArrivedPhoto
        }
    }

    /** What the start screen holds back while an image opened from it is on its way to the editor. */
    private class Waiting(
        val card: DraftCard? = null,
        val pending: String? = null,
        val photo: String? = null,
        val photoWaits: Boolean = false,
    )

    /** What the sheet shows. Another image that waits too follows once the photo is opened or dropped. */
    private fun Waiting.image(): String? = if (photo != null && photoWaits) captures.uriOf(photo) else pending

    private class Prompts(
        val message: UserMessage?,
        val refused: UnavailableReason?,
        val asking: Step?,
        val request: StartRequest?,
    )

    private enum class Step { OpenImage, PasteImage, TakePhoto, DiscardDraft, DropArrivedPhoto }

    private enum class From { StartScreen, Camera, Pending }

    private sealed interface Opening {
        data object Idle : Opening

        data object Running : Opening

        data class Done(
            val draft: DraftId,
        ) : Opening
    }

    private companion object {
        const val PENDING_IMAGE = "pendingImage"
        const val AWAITED_PHOTO = "awaitedPhoto"
        const val ARRIVED_PHOTO = "arrivedPhoto"
        const val PHOTO_WAITS = "photoWaits"

        val PHOTO_NOT_OPENED = UserMessage(MessageKey.PhotoNotOpened, kind = MessageKind.Sticky, action = MessageAction.TryAgain)
    }

    private suspend fun keptId(): DraftId? =
        drafts.drafts
            .first()
            .firstOrNull { it is StoredDraft.Restorable }
            ?.id

    private suspend fun keptDraft(): Draft? = keptId()?.let { autosaver.current(it) ?: drafts.load(it) }

    // The file can lag behind the draft in memory, so back after an edit shows its last step
    private fun draftCard(): Flow<DraftCard?> =
        combine(drafts.drafts, autosaver.open) { stored, open ->
            when (val kept = stored.firstOrNull { it is StoredDraft.Restorable } ?: stored.firstOrNull()) {
                null -> {
                    null
                }

                is StoredDraft.Damaged -> {
                    DraftCard.Damaged
                }

                is StoredDraft.Restorable -> {
                    val live = open?.takeIf { it.id == kept.id }?.draft
                    val document = live?.history?.document ?: kept.document
                    DraftCard.Restore(document.layers.size, DraftPreview(document, drafts.files(kept.id)), kept.takenHere)
                }
            }
        }
}
