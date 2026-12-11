package app.vitune.android.ui.screens.home

import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.NavigationEndpoint
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteQuickPicksTest {
    private fun song(id: String?) = Innertube.SongItem(
        info = Innertube.Info(name = id, endpoint = id?.let { NavigationEndpoint.Endpoint.Watch(videoId = it) }),
        authors = null,
        album = null,
        durationText = null,
        explicit = false,
        thumbnail = null
    )

    @Test
    fun mixesPagesWithoutRepeatsOrFavourites() {
        val first = Innertube.RelatedPage(songs = listOf(song("a"), song("fav"), song("b"), song("c")))
        val second = Innertube.RelatedPage(songs = listOf(song("x"), song("a"), song(null), song("y")))

        val merged = mergeRelatedPages(listOf(first, second), excludedSongIds = setOf("fav"))

        // Alternates between the pages, drops the favourite, the repeat and the broken item.
        assertEquals(listOf("a", "x", "b", "c", "y"), merged.songs?.map { it.key })
    }

    @Test
    fun emptyPagesGiveEmptyLists() {
        val merged = mergeRelatedPages(listOf(Innertube.RelatedPage()), excludedSongIds = emptySet())
        assertEquals(emptyList<Innertube.SongItem>(), merged.songs)
        assertEquals(emptyList<Innertube.AlbumItem>(), merged.albums)
    }
}
