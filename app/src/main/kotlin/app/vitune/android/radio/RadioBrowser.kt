package app.vitune.android.radio

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** One internet radio station from the community Radio Browser catalogue (also used by Shortwave). */
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val favicon: String? = null,
    val homepage: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val state: String? = null,
    val tags: List<String> = emptyList(),
    val codec: String? = null,
    val bitrate: Int = 0
) {
    val initials: String
        get() = name.split(' ', '-', '.', '_')
            .filter { it.isNotBlank() && it.first().isLetterOrDigit() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "FM" }

    /** "Sertanejo · São Paulo · 128 kbps" */
    val details: String
        get() = listOfNotNull(
            tags.firstOrNull()?.replaceFirstChar { it.uppercase() },
            state?.takeIf { it.isNotBlank() } ?: country?.takeIf { it.isNotBlank() },
            bitrate.takeIf { it > 0 }?.let { "$it kbps" }
        ).joinToString(" · ")

    fun toJson(): JSONObject = JSONObject()
        .put("stationuuid", id)
        .put("name", name)
        .put("url_resolved", streamUrl)
        .put("favicon", favicon.orEmpty())
        .put("homepage", homepage.orEmpty())
        .put("country", country.orEmpty())
        .put("countrycode", countryCode.orEmpty())
        .put("state", state.orEmpty())
        .put("tags", tags.joinToString(","))
        .put("codec", codec.orEmpty())
        .put("bitrate", bitrate)

    companion object {
        fun fromJson(json: JSONObject): RadioStation? {
            val id = json.optString("stationuuid").takeIf { it.isNotBlank() } ?: return null
            val url = json.optString("url_resolved").ifBlank { json.optString("url") }
                .takeIf { it.startsWith("http") } ?: return null
            fun text(key: String) = json.optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
            return RadioStation(
                id = id,
                name = text("name") ?: return null,
                streamUrl = url,
                favicon = text("favicon")?.takeIf { it.startsWith("http") },
                homepage = text("homepage"),
                country = text("country"),
                countryCode = text("countrycode"),
                state = text("state"),
                tags = json.optString("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() },
                codec = text("codec"),
                bitrate = json.optInt("bitrate", 0)
            )
        }
    }
}

/** Ways of browsing the catalogue shown as chips in the Radio tab. */
enum class RadioCategory(val tag: String?, val countryCode: String?) {
    Brazil(null, "BR"),
    World(null, null),
    Sertanejo("sertanejo", "BR"),
    Pop("pop", "BR"),
    Rock("rock", "BR"),
    Gospel("gospel", "BR"),
    News("news", "BR"),
    Mpb("mpb", "BR"),
    Jazz("jazz", null),
    Electronic("electronic", null)
}

object RadioBrowser {
    private val servers = listOf("de1", "de2", "fi1", "nl1", "at1")
        .map { "https://$it.api.radio-browser.info" }
    private const val USER_AGENT = "ViTune-Radio/1.0"
    private const val PAGE_SIZE = 60
    private const val MIN_LOCAL_RESULTS = 8

    suspend fun category(category: RadioCategory): List<RadioStation> {
        val local = search(tag = category.tag, countryCode = category.countryCode)
        // Few Brazilian stations for a genre: complete the list with the rest of the world.
        if (category.countryCode == null || category.tag == null || local.size >= MIN_LOCAL_RESULTS) return local
        val world = search(tag = category.tag, countryCode = null)
        return (local + world).distinctBy { it.id }
    }

    suspend fun search(
        name: String? = null,
        tag: String? = null,
        countryCode: String? = null
    ): List<RadioStation> {
        val query = buildMap {
            name?.takeIf { it.isNotBlank() }?.let { put("name", it.trim()) }
            tag?.let { put("tag", it) }
            countryCode?.let { put("countrycode", it) }
            put("order", "clickcount")
            put("reverse", "true")
            put("hidebroken", "true")
            put("limit", PAGE_SIZE.toString())
        }
        val body = request("/json/stations/search", query)
        val array = JSONArray(body)
        return (0 until array.length())
            .mapNotNull { index -> array.optJSONObject(index)?.let(RadioStation::fromJson) }
            .distinctBy { it.id }
    }

    /** Tells the catalogue a station was played, as its usage rules ask; failures are ignored. */
    suspend fun registerClick(station: RadioStation) {
        runCatching { request("/json/url/${Uri.encode(station.id)}", emptyMap()) }
    }

    private suspend fun request(path: String, query: Map<String, String>): String = withContext(Dispatchers.IO) {
        val queryString = query.entries.joinToString("&") { (key, value) -> "$key=${Uri.encode(value)}" }
        var lastError: Throwable? = null
        for (server in servers.shuffled()) {
            val result = runCatching {
                val connection = URL("$server$path" + if (queryString.isEmpty()) "" else "?$queryString")
                    .openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 8_000
                    connection.readTimeout = 12_000
                    connection.setRequestProperty("User-Agent", USER_AGENT)
                    connection.setRequestProperty("Accept", "application/json")
                    if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
                    connection.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    connection.disconnect()
                }
            }
            result.onSuccess { return@withContext it }
            lastError = result.exceptionOrNull()
        }
        throw lastError ?: IllegalStateException("No radio server answered")
    }
}
