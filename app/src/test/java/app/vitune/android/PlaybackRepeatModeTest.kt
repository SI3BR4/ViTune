package app.vitune.android

import app.vitune.android.utils.playbackRepeatMode

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRepeatModeTest {
    @Test fun queueLoopDoesNotRepeatASingleSong() {
        assertEquals(Player.REPEAT_MODE_OFF, playbackRepeatMode(false, true, 0))
        assertEquals(Player.REPEAT_MODE_OFF, playbackRepeatMode(false, true, 1))
        assertEquals(Player.REPEAT_MODE_ALL, playbackRepeatMode(false, true, 2))
    }

    @Test fun intentionalSingleTrackRepeatRemainsAvailable() {
        assertEquals(Player.REPEAT_MODE_ONE, playbackRepeatMode(true, true, 1))
        assertEquals(Player.REPEAT_MODE_ONE, playbackRepeatMode(true, false, 2))
    }

    @Test fun noLoopStaysOffWithAFullQueue() {
        assertEquals(Player.REPEAT_MODE_OFF, playbackRepeatMode(false, false, 10))
    }
}
