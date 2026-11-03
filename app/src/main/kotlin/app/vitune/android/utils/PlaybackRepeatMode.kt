package app.vitune.android.utils

import androidx.media3.common.Player

internal fun playbackRepeatMode(trackLoop: Boolean, queueLoop: Boolean, itemCount: Int): Int = when {
    trackLoop -> Player.REPEAT_MODE_ONE
    // A queue loop must not silently become a single-track loop while radio loads or fails.
    queueLoop && itemCount > 1 -> Player.REPEAT_MODE_ALL
    else -> Player.REPEAT_MODE_OFF
}
