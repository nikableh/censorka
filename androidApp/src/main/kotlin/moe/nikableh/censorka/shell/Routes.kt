package moe.nikableh.censorka.shell

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object StartKey : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data object AboutKey : NavKey

/** The editor always loads the autosaved draft, so the key carries nothing. */
@Serializable
data object EditorKey : NavKey
