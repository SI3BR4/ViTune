package app.vitune.android.radio

import app.vitune.android.utils.asMediaItem
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.bodies.SearchBody
import app.vitune.providers.innertube.requests.searchPage
import app.vitune.providers.innertube.utils.from
import androidx.media3.common.MediaItem
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

/** What a station announces, split into song and artist when it uses the usual "Artist - Title" form. */
internal data class RadioSongTitle(val title: String, val artist: String?) {
    val query get() = listOfNotNull(artist, title).joinToString(" ")
}

private val noise = Regex("""\s*[(\[][^)\]]*(ao vivo|live|radio edit|official|clipe|video)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

internal fun parseRadioTitle(raw: String): RadioSongTitle? {
    val text = raw.replace(noise, "").replace(Regex("\\s+"), " ").trim().trim('-', '–', '|', ' ')
    if (text.length < 2) return null
    val parts = text.split(Regex("\\s+[-–|]\\s+"), limit = 2).map { it.trim() }.filter { it.isNotEmpty() }
    return if (parts.size == 2) RadioSongTitle(title = parts[1], artist = parts[0]) else RadioSongTitle(title = text, artist = null)
}

private fun words(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace(Regex("[^a-z0-9 ]"), " ")
    .split(' ').filter { it.isNotBlank() && it !in setOf("feat", "ft", "part", "e", "and", "the", "o", "a") }.toSet()

private fun similarity(a: String, b: String): Double {
    val left = words(a)
    val right = words(b)
    if (left.isEmpty() || right.isEmpty()) return 0.0
    return 2.0 * left.intersect(right).size / (left.size + right.size)
}

/** 0..1: how well a search result matches what the station announced. Stations sometimes swap artist and title. */
internal fun radioMatchScore(announced: RadioSongTitle, title: String, artists: String): Double {
    val direct = similarity(announced.title, title) * 0.7 + (announced.artist?.let { similarity(it, artists) } ?: 0.6) * 0.3
    val swapped = announced.artist?.let { similarity(it, title) * 0.7 + similarity(announced.title, artists) * 0.3 } ?: 0.0
    val loose = similarity(announced.query, "$artists $title") * 0.9
    return maxOf(direct, swapped, loose)
}

/** Finds the announced song in the app's own catalog (YouTube Music), or null if nothing is close enough. */
internal suspend fun findRadioSong(announced: RadioSongTitle): MediaItem? {
    val songs = withTimeoutOrNull(15000L) {
        Innertube.searchPage(
            body = SearchBody(query = announced.query, params = Innertube.SearchFilter.Song.value),
            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
        )?.getOrNull()?.items.orEmpty()
    }.orEmpty()
    return songs.take(8).map { song ->
        song to radioMatchScore(announced, song.info?.name.orEmpty(), song.authors.orEmpty().mapNotNull { it.name }.joinToString(" "))
    }.filter { it.second >= 0.6 }.maxByOrNull { it.second }?.first?.asMediaItem
}
