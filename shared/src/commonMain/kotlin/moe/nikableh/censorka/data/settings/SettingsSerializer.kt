package moe.nikableh.censorka.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.okio.OkioSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import moe.nikableh.censorka.domain.settings.Settings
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
            classDiscriminator = "type"
        }

    override val defaultValue: Settings = Settings()

    // DataStore writes the defaults over a file that is refused here, so every version since the first release has to pass
    override suspend fun readFrom(source: BufferedSource): Settings =
        try {
            val dto = json.decodeFromString(SettingsDto.serializer(), source.readUtf8())
            if (dto.formatVersion < Settings.OLDEST_VERSION) throw CorruptionException("Settings version ${dto.formatVersion} is not read")
            dto.toDomain(json)
        } catch (e: SerializationException) {
            throw CorruptionException("Settings file cannot be read", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("Settings file cannot be read", e)
        }

    override suspend fun writeTo(
        t: Settings,
        sink: BufferedSink,
    ) {
        sink.writeUtf8(json.encodeToString(SettingsDto.serializer(), t.toDto(json)))
    }
}
