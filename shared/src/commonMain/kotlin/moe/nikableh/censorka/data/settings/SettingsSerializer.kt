package moe.nikableh.censorka.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.okio.OkioSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.settings.SnapSteps
import okio.BufferedSink
import okio.BufferedSource

internal object SettingsSerializer : OkioSerializer<Settings> {
    // A file from a newer version may carry fields or values this build does not know, so read what fits and default the rest.
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
            prettyPrint = true
        }

    override val defaultValue: Settings = Settings()

    override suspend fun readFrom(source: BufferedSource): Settings =
        try {
            val settings = json.decodeFromString(Settings.serializer(), source.readUtf8())
            settings.copy(snapStepDegrees = SnapSteps.coerce(settings.snapStepDegrees))
        } catch (e: SerializationException) {
            throw CorruptionException("Settings file cannot be read", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("Settings file cannot be read", e)
        }

    override suspend fun writeTo(
        t: Settings,
        sink: BufferedSink,
    ) {
        sink.writeUtf8(json.encodeToString(Settings.serializer(), t.copy(formatVersion = Settings.FORMAT_VERSION)))
    }
}
