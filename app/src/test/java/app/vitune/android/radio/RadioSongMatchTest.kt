package app.vitune.android.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioSongMatchTest {
    @Test
    fun splitsArtistAndTitle() {
        assertEquals(RadioSongTitle("Evidências", "Chitãozinho & Xororó"), parseRadioTitle("Chitãozinho & Xororó - Evidências"))
        assertEquals(RadioSongTitle("Blinding Lights", "The Weeknd"), parseRadioTitle("The Weeknd – Blinding Lights (Radio Edit)"))
        assertEquals(RadioSongTitle("Só uma música", null), parseRadioTitle("  Só uma música  "))
        assertNull(parseRadioTitle(" - "))
    }

    @Test
    fun keepsHyphenatedWords() {
        assertEquals(RadioSongTitle("Hey-Ho", "Artista"), parseRadioTitle("Artista - Hey-Ho"))
    }

    @Test
    fun scoresMatchesAndRejectsOtherSongs() {
        val announced = parseRadioTitle("Chitaozinho e Xororo - Evidencias")!!
        assertTrue(radioMatchScore(announced, "Evidências", "Chitãozinho & Xororó") >= 0.9)
        assertTrue(radioMatchScore(announced, "Página de Amigos", "Chitãozinho & Xororó") < 0.6)
        // Some stations send "Title - Artist".
        val swapped = parseRadioTitle("Evidências - Chitãozinho & Xororó")!!
        assertTrue(radioMatchScore(swapped, "Evidências", "Chitãozinho & Xororó") >= 0.9)
    }
}
