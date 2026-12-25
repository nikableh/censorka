package moe.nikableh.censorka.shell

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import moe.nikableh.censorka.domain.draft.DraftId

@Serializable
data object StartKey : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data object AboutKey : NavKey

/**
 * [draft] is the value of the [DraftId] the editor loads. [openId] is new for every opening, so an editor reopened while the
 * last one is still leaving gets its own ViewModel instead of the last image's.
 */
@Serializable
data class EditorKey(
    val draft: String,
    val openId: Long,
) : NavKey

/** Frame 13, for the draft of the editor below it. [openId] is new for every opening, so each gets its own ViewModel and file name. */
@Serializable
data class ExportKey(
    val draft: String,
    val openId: Long,
) : NavKey
