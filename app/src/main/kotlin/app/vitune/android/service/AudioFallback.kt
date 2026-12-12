package app.vitune.android.service

import android.util.Log
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.PlayerResponse
import app.vitune.providers.innertube.models.bodies.PlayerBody
import app.vitune.providers.innertube.requests.player
import app.vitune.providers.innertube.requests.backupPlayerContexts
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "AudioFallback"
private const val CHECK_TIMEOUT_MS = 8_000

/** An audio link taken straight from YouTube, without yt-dlp. */
data class DirectAudio(
    val url: String,
    val itag: Int,
    val mimeType: String,
    val bitrate: Long?,
    val contentLength: Long?,
    val response: PlayerResponse
)

/**
 * The audio-only formats of a reply that carry a ready link (no cipher to solve), best first:
 * Opus 251 and AAC 140 (what YouTube Music itself plays), then by bitrate.
 */
internal fun PlayerResponse.directAudioFormats(): List<PlayerResponse.StreamingData.AdaptiveFormat> =
    streamingData?.adaptiveFormats.orEmpty()
        .filter { it.url != null && it.mimeType.startsWith("audio/") }
        .sortedWith(
            compareByDescending<PlayerResponse.StreamingData.AdaptiveFormat> { it.itag == 251 || it.itag == 140 }
                .thenByDescending { it.bitrate ?: 0L }
        )

/**
 * Backup sources for when yt-dlp fails, all of them YouTube itself (no third-party servers):
 * 1. the reply the app already got before calling yt-dlp;
 * 2. asking again as other YouTube clients (Vision Pro, iOS Producer, iPhone, Android Music,
 *    TV, web), one by one.
 * Every link is tried near the END of the song first: YouTube often lets the first minute
 * through and blocks the rest, so a link that only works at the start is skipped silently.
 */
suspend fun findDirectAudio(
    videoId: String,
    first: PlayerResponse?,
    isUsable: (url: String, contentLength: Long?) -> Boolean = ::answersAudio
): DirectAudio? {
    val tried = mutableSetOf<String>()

    fun pick(response: PlayerResponse?): DirectAudio? {
        response ?: return null
        if (response.playabilityStatus?.status != "OK") return null
        if (response.videoDetails?.videoId?.let { it != videoId } == true) return null
        return response.directAudioFormats().firstNotNullOfOrNull { format ->
            val url = format.url ?: return@firstNotNullOfOrNull null
            if (!tried.add(url) || !isUsable(url, format.contentLength)) return@firstNotNullOfOrNull null
            DirectAudio(
                url = url,
                itag = format.itag,
                mimeType = format.mimeType,
                bitrate = format.bitrate,
                contentLength = format.contentLength,
                response = response
            )
        }
    }

    pick(first)?.let { return it.also { log("$videoId: using the app's own reply (itag ${it.itag})") } }

    val firstClient = first?.context?.client?.clientName
    for (context in Innertube.backupPlayerContexts) {
        if (context.client.clientName == firstClient) continue
        val response = Innertube.player(PlayerBody(videoId = videoId), context)?.getOrNull()
        pick(response)?.let {
            log("$videoId: using ${context.client.clientName} (itag ${it.itag})")
            return it
        }
    }

    log("$videoId: no backup source answered")
    return null
}

// Logcat is absent in plain unit tests.
private fun log(message: String) = runCatching { Log.i(TAG, message) }

/** True when the link gives audio up to the end (YouTube answers blocked parts with 403). */
private fun answersAudio(url: String, contentLength: Long?): Boolean = runCatching {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = CHECK_TIMEOUT_MS
        connection.readTimeout = CHECK_TIMEOUT_MS
        val end = contentLength?.takeIf { it > 2 }?.minus(1)
        connection.setRequestProperty("Range", if (end != null) "bytes=${end - 1}-$end" else "bytes=0-1")
        connection.responseCode in 200..299
    } finally {
        connection.disconnect()
    }
}.getOrDefault(false)
