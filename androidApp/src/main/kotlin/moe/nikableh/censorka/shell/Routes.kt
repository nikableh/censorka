package moe.nikableh.censorka.shell

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object StartKey : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data object AboutKey : NavKey

/**
 * The editor always loads the autosaved draft. [openId] is new for every opening, so an editor reopened while the
 * last one is still leaving gets its own ViewModel instead of the last image's.
 */
@Serializable
data class EditorKey(
    val openId: Long,
) : NavKey

/** Frame 13. [openId] is new for every opening, so each gets its own ViewModel and file name. */
@Serializable
data class ExportKey(
    val openId: Long,
) : NavKey
