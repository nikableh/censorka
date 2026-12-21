package moe.nikableh.censorka.ui.start

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.nikableh.censorka.data.crash.CrashReportRepository
import moe.nikableh.censorka.data.crash.ProcessExits
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.DraftRepository
import moe.nikableh.censorka.data.draft.DraftStatus
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.data.image.ImageOpener
import moe.nikableh.censorka.data.image.OpenFailure
import moe.nikableh.censorka.data.image.OpenResult
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class StartViewModel(
    @Assisted savedState: SavedStateHandle,
    private val drafts: DraftRepository,
    private val opener: ImageOpener,
    private val autosaver: Autosaver,
    private val crashReports: CrashReportRepository,
    private val exportCache: ExportCache,
    private val processExits: ProcessExits,
) : ViewModel() {
    private val clipboardHasImage = MutableStateFlow(false)
    private val pasteRefused = MutableStateFlow(false)
    private val userMessage = MutableStateFlow<UserMessage?>(null)
    private val opening = MutableStateFlow(Opening.Idle)

    // The draft of an image opened from here is the editor's, so its card waits until this screen is shown again
    private val openedDraftHidden = MutableStateFlow(false)
    private val crashShare = MutableStateFlow<String?>(null)

    // Saved state comes back with the task, as the share's read grant does, so a restore from Recents shows the sheet again
    private val pendingShare = savedState.getMutableStateFlow<String?>(PENDING_SHARE, null)
    private var startChecked = false

    val uiState: StateFlow<StartUiState> =
        combine(
            // A share waits with the card, so its sheet never shows without the draft it would replace
            combine(clipboardHasImage, draftCard(), pendingShare, openedDraftHidden) { hasImage, card, share, hidden ->
                Triple(hasImage, card.takeUnless { hidden }, share.takeUnless { hidden })
            },
            combine(userMessage, pasteRefused, ::Pair),
            opening,
            crashReports.latest,
            crashShare,
        ) { (hasImage, card, share), (message, pasteRefused), opening, crash, crashShare ->
            val openImage =
                if (opening == Opening.Running) Availability.Unavailable(UnavailableReason.ImageOpening) else Availability.Available
            StartUiState(
                pasteImage =
                    when {
                        !openImage.isAvailable -> openImage
                        hasImage -> Availability.Available
                        else -> Availability.Unavailable(UnavailableReason.ClipboardHasNoImage)
                    },
                pasteRefused = pasteRefused,
                draftCard = card,
                waitingShare = share.takeIf { opening == Opening.Idle },
                userMessage = message,
                openImage = openImage,
                openEditor = opening == Opening.Done,
                crashCard = crash != null,
                shareCrashReport = crashShare,
            )
        }.onStart { startChecks() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StartUiState())

    /**
     * Open image and Paste end here with a content URI, and a share once [onImageShared] lets it through. The image
     * replaces any draft that was there, and the editor opens once its copy is saved.
     */
    fun onImageChosen(uri: String) = open(uri)

    /**
     * A share, an edit request from another app, or a pick or paste from a launcher shortcut. Open image sits beside
     * the restore card, but these come from outside the start screen, where the card was not in sight, so they never
     * replace a draft with unexported changes on their own. The image waits in the shared image sheet instead. The draft in memory is read first, since the file can lag behind it. A share that comes while
     * another image opens follows it, as that image has no edits yet. A second share takes the place of the first.
     */
    fun onImageShared(uri: String) {
        pendingShare.value = uri
        viewModelScope.launch {
            val waits = autosaver.load()?.hasUnexportedChanges == true
            if (!waits && pendingShare.value == uri) open(uri, shared = true)
        }
    }

    /** Replace in the sheet, or Open when no draft is left. It discards the draft. */
    fun onSharedImageOpenClicked() {
        pendingShare.value?.let { open(it, shared = true) }
    }

    /** Swiping the sheet away, back or Not now, the only ways a waiting share goes without being opened. */
    fun onSharedImageDismissed() {
        pendingShare.value = null
    }

    private fun open(
        uri: String,
        shared: Boolean = false,
    ) {
        // Every way in is unavailable meanwhile, and the state says why. A share opens once this one is done
        if (opening.value == Opening.Running) return
        opening.value = Opening.Running
        openedDraftHidden.value = true
        viewModelScope.launch {
            val result = opener.open(uri)
            // A draft that could not be deleted can be retried, an image that does not read cannot
            val keepsShare = result is OpenResult.Failed && result.reason == OpenFailure.DraftNotDeleted
            if (shared && !keepsShare) pendingShare.compareAndSet(uri, null)
            when (result) {
                OpenResult.Opened -> {
                    val next = pendingShare.value
                    opening.value = if (next == null) Opening.Done else Opening.Idle
                    if (next != null) open(next, shared = true)
                }

                is OpenResult.Failed -> {
                    opening.value = Opening.Idle
                    openedDraftHidden.value = false
                    userMessage.value = UserMessage(result.reason.toMessageKey(), kind = MessageKind.Sticky)
                }
            }
        }
    }

    /**
     * Paste found no image URI in the clipboard. The button takes the tap while it is greyed, and the launcher shortcut
     * runs whatever the clipboard holds.
     */
    fun onClipboardImageMissing() {
        pasteRefused.value = true
    }

    fun onPasteRefusalShown() {
        pasteRefused.value = false
    }

    fun onRestoreClicked() {
        if (opening.value == Opening.Idle) opening.value = Opening.Done
    }

    fun onEditorOpened() {
        if (opening.value == Opening.Done) opening.value = Opening.Idle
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

    fun onDiscardDraftClicked() {
        viewModelScope.launch {
            if (!autosaver.discard()) userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
        }
    }

    fun onDismissDamagedDraftClicked() {
        viewModelScope.launch {
            if (!drafts.dismissDamaged()) userMessage.value = UserMessage(MessageKey.DraftNotDeleted, kind = MessageKind.Sticky)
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
     * Files Share and Copy handed out belong to an image that is closed by now, or to the last process. A native
     * crash or a hang of the last process never reached the exception handler, so its report is written here. Once
     * per process, since Start is the first screen.
     */
    private suspend fun startChecks() {
        if (startChecked) return
        startChecked = true
        exportCache.clear()
        // A report that could not be written has nothing the user could do about it
        processExits.unseenReport()?.let { crashReports.save(it) }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    private enum class Opening { Idle, Running, Done }

    private companion object {
        const val PENDING_SHARE = "pendingShare"
    }

    private fun OpenFailure.toMessageKey(): MessageKey =
        when (this) {
            OpenFailure.NotReadable -> MessageKey.ImageNotOpened
            OpenFailure.NotAnImage -> MessageKey.ImageNotSupported
            OpenFailure.DraftNotDeleted -> MessageKey.DraftNotDeleted
        }

    // The status stays equal while a restored draft keeps its layer count, and the file can lag behind the draft in
    // memory, so the card follows that draft whenever there is one. Back after such an edit then shows its last step
    private fun draftCard(): Flow<DraftCard?> =
        combine(drafts.status, autosaver.draft, ::Pair).mapLatest { (status, live) -> status.toCard(live) }

    private suspend fun DraftStatus.toCard(live: Draft?): DraftCard? =
        when (this) {
            DraftStatus.None -> {
                null
            }

            is DraftStatus.Restorable -> {
                val draft = live ?: drafts.load()
                DraftCard.Restore(
                    draft
                        ?.history
                        ?.document
                        ?.layers
                        ?.size ?: layerCount,
                    draft?.let { DraftPreview(it.history.document, drafts.sourcePath) },
                )
            }

            DraftStatus.Damaged -> {
                DraftCard.Damaged
            }
        }
}
