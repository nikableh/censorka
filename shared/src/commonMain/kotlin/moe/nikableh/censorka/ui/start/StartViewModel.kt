package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.nikableh.censorka.data.crash.CrashReportRepository
import moe.nikableh.censorka.data.crash.ProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.StoredDraft
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.data.image.OpenFailure
import moe.nikableh.censorka.data.image.PhotoCaptures
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.DraftId
import moe.nikableh.censorka.domain.id.IdGenerator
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
    private val ids: IdGenerator,
) : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)
    private val hasCameraApp = MutableStateFlow(false)
    private val refused = MutableStateFlow<UnavailableReason?>(null)
    private val request = MutableStateFlow<StartRequest?>(null)

    private val asking = MutableStateFlow<Asking?>(null)
    private val userMessage = MutableStateFlow<UserMessage?>(null)
    private val opening = MutableStateFlow<Opening>(Opening.Idle)

    // The draft of an image opened from here is the editor's, so its row waits until this screen is shown again
    private val hiddenDrafts = MutableStateFlow<Set<DraftId>>(emptySet())
    private val swiped = MutableStateFlow(Swiped())
    private val crashShare = MutableStateFlow<String?>(null)

    // An image that came while another one was opening
    private var nextImage: String? = null

    // The names of a photo the camera app has yet to give back, and of those it gave back that no draft holds yet.
    // Android may kill this process while the camera is open, and both have to outlive that
    private val awaitedPhoto = savedState.getMutableStateFlow<String?>(AWAITED_PHOTO, null)
    private val arrivedPhotos = savedState.getMutableStateFlow<List<String>>(ARRIVED_PHOTOS, emptyList())
    private var startChecked = false

    val uiState: StateFlow<StartUiState> =
        combine(
            combine(draftRows(), arrivedPhotos, swiped, ::Triple),
            combine(clipboardHasImage, hasCameraApp, ::Pair),
            combine(userMessage, refused, asking, request, ::Prompts),
            opening,
            combine(crashReports.latest, crashShare, ::Pair),
        ) { (rows, photos, swiped), (hasImage, hasCamera), prompts, opening, (crash, crashShare) ->
            val openImage =
                if (opening == Opening.Running) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available
            // It steps aside for the question it leads to and is back after Keep photo
            val photoFailed = photos.isNotEmpty() && opening == Opening.Idle && prompts.asking == null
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
                deleteAsked = prompts.asking?.subject,
                drafts = rows,
                // onUserMessageAction and onUserMessageShown go through them in this order too
                userMessage = swiped.message ?: prompts.message ?: if (photoFailed) PHOTO_NOT_OPENED else null,
                openImage = openImage,
                openEditor = (opening as? Opening.Done)?.draft,
                crashCard = crash != null,
                shareCrashReport = crashShare,
            )
        }.onStart { startChecks() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

    /** The app opens the picker once [StartUiState.request] says so. */
    fun onOpenImageClicked() {
        if (opening.value == Opening.Idle) request.value = StartRequest.PickImage
    }

    fun onPasteImageClicked() {
        when {
            opening.value != Opening.Idle -> {}

            clipboardHasImage.value -> {
                request.value = StartRequest.PasteImage
            }

            else -> {
                onClipboardImageMissing()
            }
        }
    }

    fun onTakePhotoClicked() {
        if (opening.value == Opening.Idle) viewModelScope.launch { requestPhoto() }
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

    /** The camera app closed. It leaves [taken] false when the user backed out, and then nothing changes. */
    fun onPhotoReturned(taken: Boolean) {
        val photo = awaitedPhoto.value ?: return
        viewModelScope.launch {
            if (!taken || !captures.isWritten(photo)) {
                awaitedPhoto.compareAndSet(photo, null)
                captures.delete(photo)
                if (taken) userMessage.value = UserMessage(MessageKey.ImageNotOpened, kind = MessageKind.Sticky)
                return@launch
            }
            arrivedPhotos.update { it + photo }
            awaitedPhoto.compareAndSet(photo, null)
            open(Image(captures.uriOf(photo), photo))
        }
    }

    /** No camera app took the request. */
    fun onCameraMissing() {
        refused.value = UnavailableReason.CameraNotOpened
        val photo = awaitedPhoto.value ?: return
        awaitedPhoto.value = null
        viewModelScope.launch { captures.delete(photo) }
    }

    /** Undo for the swiped drafts, or Try again on a photo that could not be opened. */
    fun onUserMessageAction() {
        if (swiped.value.undoable.isNotEmpty()) {
            swiped.update { Swiped(hidden = it.hidden - it.undoable) }
            return
        }
        arrivedPhotos.value.firstOrNull()?.let { open(Image(captures.uriOf(it), it)) }
    }

    private suspend fun dropPhoto(photo: String) {
        arrivedPhotos.update { it - photo }
        captures.delete(photo)
    }

    fun onCameraAppChanged(hasCameraApp: Boolean) {
        this.hasCameraApp.value = hasCameraApp
    }

    /**
     * Open image, Paste, a share, an edit request from another app and the launcher shortcuts end here with a content URI.
     * The editor opens once its copy is saved. One that comes while another image opens follows it, and the last of
     * several is the one that opens.
     */
    fun onImageChosen(uri: String) {
        if (opening.value == Opening.Running) nextImage = uri else open(Image(uri))
    }

    private fun open(first: Image) {
        // A photo that comes back meanwhile stays among the arrived ones, whose message offers Try again
        if (opening.value == Opening.Running) return
        val passedOver = (opening.value as? Opening.Done)?.draft
        opening.value = Opening.Running
        viewModelScope.launch {
            // The editor never got to it
            passedOver?.let { autosaver.leave(it) }
            var image = first
            while (true) {
                val id = DraftId(ids.newId())
                hiddenDrafts.update { it + id }
                try {
                    // Stopping halfway would strand a copy of the image
                    val failure = withContext(NonCancellable) { opener.open(id, image.uri, takenHere = image.photo != null) }
                    ensureActive()
                    if (failure == null) image.photo?.let { dropPhoto(it) }
                    val next = nextImage
                    nextImage = null
                    if (next == null) {
                        finishOpening(id, image, failure)
                        opening.first { it != Opening.Done(id) }
                        return@launch
                    }
                    if (failure == null) autosaver.leave(id)
                    image = Image(next)
                } catch (e: CancellationException) {
                    // The app closed before the editor took the image. Android clears this ViewModel up to seconds after
                    // back, so the image may have opened meanwhile
                    withContext(NonCancellable) { autosaver.leave(id) }
                    throw e
                }
            }
        }
    }

    private fun finishOpening(
        id: DraftId,
        image: Image,
        failure: OpenFailure?,
    ) {
        if (failure == null) {
            opening.value = Opening.Done(id)
            return
        }
        opening.value = Opening.Idle
        hiddenDrafts.value = emptySet()
        // A photo brings its own message with Try again
        if (image.photo == null) userMessage.value = UserMessage(failure.toMessageKey(), kind = MessageKind.Sticky)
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

    fun onDraftClicked(id: DraftId) {
        if (opening.value == Opening.Idle) opening.value = Opening.Done(id)
    }

    /**
     * Whether [id] is still the draft to open. The screen may hold a [StartUiState.openEditor] from before a share that
     * took its place.
     */
    fun stillOpens(id: DraftId): Boolean = opening.value == Opening.Done(id)

    /** The files Share and Copy handed out for the image before go now, so a Copy still pastes after its image is left. */
    fun onEditorOpened() {
        if (opening.value is Opening.Done) opening.value = Opening.Idle
        viewModelScope.launch { exportCache.clear() }
    }

    /** Another screen or app takes this one's place, and Undo goes with it. A rotation does not count. */
    fun onHidden() = deleteSwiped()

    /**
     * The screen comes into view: when it first shows, on back, and as soon as a back gesture starts to uncover it. The
     * row of an image opened from here shows only from then on, so it never flashes while the editor opens over it.
     */
    fun onShown() {
        if (opening.value == Opening.Idle) hiddenDrafts.value = emptySet()
    }

    fun onClipboardChanged(hasImage: Boolean) {
        clipboardHasImage.value = hasImage
    }

    /**
     * A row was swiped away. It hides at once and its files go when Undo does, so a kill before that brings it back. Rows
     * swiped while Undo shows join the others, and Undo then brings all of them back.
     */
    fun onDraftSwiped(id: DraftId) {
        if (opening.value != Opening.Idle) return
        swiped.update { Swiped(hidden = it.hidden + id, undoable = it.undoable + id) }
    }

    private fun deleteSwiped() {
        val going = swiped.value.undoable
        if (going.isEmpty()) return
        swiped.update { it.copy(undoable = it.undoable - going) }
        viewModelScope.launch {
            // Back can clear this ViewModel right after it hides the screen
            val kept = withContext(NonCancellable) { going.filterNot { autosaver.discard(it) } }
            if (kept.isEmpty()) return@launch
            swiped.update { it.copy(hidden = it.hidden - kept.toSet()) }
            userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        }
    }

    /** The bin asks first. A damaged draft is read again before, since a read error may have passed. */
    fun onDeleteDraftClicked(id: DraftId) {
        if (opening.value != Opening.Idle) return
        viewModelScope.launch {
            val listedAsDamaged =
                uiState.value.drafts
                    .orEmpty()
                    .any { it is DraftRow.Damaged && it.id == id }
            asking.value =
                when (val draft = drafts.reread(id)) {
                    null -> null
                    is StoredDraft.Damaged -> Asking(DeleteSubject.DamagedDraft, draft = id)
                    is StoredDraft.Restorable if listedAsDamaged -> null
                    is StoredDraft.Restorable -> Asking(if (draft.takenHere) DeleteSubject.Photo else DeleteSubject.Draft, draft = id)
                }
        }
    }

    fun onDeleteConfirmed() {
        val asked = asking.value ?: return
        asking.value = null
        viewModelScope.launch {
            asked.photo?.let { dropPhoto(it) }
            if (asked.draft != null && !autosaver.discard(asked.draft)) {
                userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
            }
        }
    }

    fun onDeleteDismissed() {
        asking.value = null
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
     * Files Share and Copy handed out belong to the last process. So does a photo that saved state does not know. The camera app's write can start this process before its result is in, but
     * saved state is back by the time this runs. A native crash or a hang of the last process never reached the
     * exception handler, so its report is written here. Once per process, since Start is the first screen.
     */
    private suspend fun startChecks() {
        if (startChecked) return
        startChecked = true
        exportCache.clear()
        captures.deleteLeftovers(keep = arrivedPhotos.value.toSet() + setOfNotNull(awaitedPhoto.value))
        // A report that could not be written has nothing the user could do about it
        processExits.unseenReport()?.let { crashReports.save(it) }
    }

    /**
     * Swiped drafts are deleted once their message has gone. A photo that did not open is gone for good after its own, so
     * dismissing that asks.
     */
    fun onUserMessageShown() {
        when {
            swiped.value.undoable.isNotEmpty() -> deleteSwiped()
            userMessage.value != null -> userMessage.value = null
            else -> asking.value = arrivedPhotos.value.firstOrNull()?.let { Asking(DeleteSubject.Photo, photo = it) }
        }
    }

    // The file can lag behind the draft in memory, so back after an edit shows its last step
    private fun draftRows(): Flow<List<DraftRow>> =
        combine(drafts.drafts, autosaver.open, hiddenDrafts, swiped) { stored, open, opened, swiped ->
            stored.filter { it.id !in opened && it.id !in swiped.hidden }.map { draft ->
                when (draft) {
                    is StoredDraft.Damaged -> {
                        DraftRow.Damaged(draft.id)
                    }

                    is StoredDraft.Restorable -> {
                        val document =
                            open
                                ?.takeIf { it.id == draft.id }
                                ?.draft
                                ?.history
                                ?.document ?: draft.document
                        val preview = DraftPreview(document, drafts.files(draft.id))
                        DraftRow.Restorable(draft.id, draft.savedAt, document.layers.size, preview, draft.takenHere)
                    }
                }
            }
        }

    /** An image to open. [photo] is its name in [captures] when the camera app gave it back. */
    private class Image(
        val uri: String,
        val photo: String? = null,
    )

    /** What waits for an answer before it is deleted, a draft or a photo that did not open. */
    private class Asking(
        val subject: DeleteSubject,
        val draft: DraftId? = null,
        val photo: String? = null,
    )

    /** The rows swiped away. Those in [undoable] still have their files, and the others are being deleted or gone. */
    private data class Swiped(
        val hidden: Set<DraftId> = emptySet(),
        val undoable: Set<DraftId> = emptySet(),
    ) {
        // The count makes each further swipe a new message, which shows for the full time again
        val message: UserMessage?
            get() =
                undoable.size.takeIf { it > 0 }?.let {
                    UserMessage(MessageKey.DraftsDeleted, listOf(it.toString()), action = MessageAction.Undo)
                }
    }

    private class Prompts(
        val message: UserMessage?,
        val refused: UnavailableReason?,
        val asking: Asking?,
        val request: StartRequest?,
    )

    private sealed interface Opening {
        data object Idle : Opening

        data object Running : Opening

        data class Done(
            val draft: DraftId,
        ) : Opening
    }

    private companion object {
        const val AWAITED_PHOTO = "awaitedPhoto"
        const val ARRIVED_PHOTOS = "arrivedPhotos"

        val PHOTO_NOT_OPENED = UserMessage(MessageKey.PhotoNotOpened, kind = MessageKind.Sticky, action = MessageAction.TryAgain)
    }
}
