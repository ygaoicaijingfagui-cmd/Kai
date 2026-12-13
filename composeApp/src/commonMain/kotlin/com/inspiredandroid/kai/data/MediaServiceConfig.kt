package com.inspiredandroid.kai.data

import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class MediaKind {
    IMAGE,
    VIDEO,
}

/**
 * A service dedicated to producing media (images or videos) rather than chat completions.
 *
 * Kept separate from [Service] because the request/response shape is different: media endpoints
 * take a prompt and return bytes (directly or via a task id), never a chat transcript.
 */
@Serializable
data class MediaServiceConfig(
    val id: String,
    val name: String,
    val kind: MediaKind = MediaKind.IMAGE,
    /** Base URL including the API version, e.g. `https://api.nftai.fun/v1`. */
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    /** Image size passed through as `size`, e.g. `1024x1024`. */
    val size: String = "1024x1024",
    /** Video resolution passed through as `resolution`, e.g. `720p`. */
    val resolution: String = "720p",
    /** Video length in seconds, passed through as `duration`. */
    val duration: Int = 8,
)

/** Persisted list of media services plus the folder their output is written to. */
class MediaStore(private val settings: Settings) {
    private val json = Json { ignoreUnknownKeys = true }

    fun services(): List<MediaServiceConfig> = runCatching {
        json.decodeFromString<List<MediaServiceConfig>>(settings.getString(SERVICES_KEY, "[]"))
    }.getOrDefault(emptyList())

    fun saveServices(services: List<MediaServiceConfig>) {
        settings.putString(SERVICES_KEY, json.encodeToString(services))
    }

    fun folder(): String = settings.getString(FOLDER_KEY, DEFAULT_FOLDER).ifBlank { DEFAULT_FOLDER }

    fun setFolder(value: String) {
        settings.putString(FOLDER_KEY, value.trim().ifBlank { DEFAULT_FOLDER })
    }

    companion object {
        const val DEFAULT_FOLDER = "/sdcard/Download/AI产物"
        private const val SERVICES_KEY = "media_services"
        private const val FOLDER_KEY = "media_output_folder"
    }
}
