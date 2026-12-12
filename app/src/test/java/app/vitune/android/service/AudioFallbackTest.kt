package app.vitune.android.service

import app.vitune.providers.innertube.models.PlayerResponse
import app.vitune.providers.innertube.models.PlayerResponse.StreamingData.AdaptiveFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFallbackTest {
    private fun format(itag: Int, mime: String, bitrate: Long, url: String?, cipher: String? = null) = AdaptiveFormat(
        itag = itag, mimeType = mime, bitrate = bitrate, averageBitrate = null, contentLength = 1000L,
        audioQuality = null, approxDurationMs = null, lastModified = null, loudnessDb = null,
        audioSampleRate = null, url = url, signatureCipher = cipher
    )

    private fun response(vararg formats: AdaptiveFormat, status: String = "OK", videoId: String? = "abc") = PlayerResponse(
        playabilityStatus = PlayerResponse.PlayabilityStatus(status = status),
        playerConfig = null,
        streamingData = PlayerResponse.StreamingData(adaptiveFormats = formats.toList(), expiresInSeconds = null),
        videoDetails = PlayerResponse.VideoDetails(videoId = videoId)
    )

    private val reply = response(
        format(137, "video/mp4; codecs=\"avc1\"", 900_000, "https://v/137"),
        format(139, "audio/mp4; codecs=\"mp4a.40.5\"", 50_000, "https://a/139"),
        format(140, "audio/mp4; codecs=\"mp4a.40.2\"", 130_000, "https://a/140"),
        format(250, "audio/webm; codecs=\"opus\"", 70_000, "https://a/250"),
        format(251, "audio/webm; codecs=\"opus\"", 160_000, null, cipher = "s=xyz")
    )

    @Test
    fun onlyReadyAudioLinksBestFirst() {
        // 251 needs a cipher (only yt-dlp can solve it), video is never used.
        assertEquals(listOf(140, 250, 139), reply.directAudioFormats().map { it.itag })
    }

    @Test
    fun usesTheAppsOwnReplyWhenItsLinkWorks() = runBlocking {
        val audio = findDirectAudio("abc", reply) { _, _ -> true }
        assertEquals("https://a/140", audio?.url)
        assertEquals(140, audio?.itag)
    }

    @Test
    fun skipsBlockedLinksSilently() = runBlocking {
        val audio = findDirectAudio("abc", reply) { url, _ -> url != "https://a/140" }
        assertEquals("https://a/250", audio?.url)
    }
}
