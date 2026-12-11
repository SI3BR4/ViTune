package app.vitune.android.radio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

/** Talks to [RadioPlaybackService] and exposes what the Radio screens need to draw. */
object RadioController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private var connecting = false
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var queue: List<RadioStation> = emptyList()
    private var sleepJob: Job? = null

    var current by mutableStateOf<RadioStation?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set
    /** Song title the station announces (ICY metadata), when it does. */
    var nowPlaying by mutableStateOf<String?>(null)
        private set
    var sleepAtMillis by mutableStateOf<Long?>(null)
        private set

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (playing) hasError = false
        }

        override fun onPlaybackStateChanged(state: Int) {
            isBuffering = state == Player.STATE_BUFFERING
        }

        override fun onPlayerError(error: PlaybackException) {
            hasError = true
            isBuffering = false
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // The service swaps in the announced song's name on the same station: not a new station.
            if (mediaItem != null && mediaItem.mediaId == current?.id && reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            current = mediaItem?.mediaId?.let { id -> queue.firstOrNull { it.id == id } }
            nowPlaying = null
            hasError = false
            current?.let { station -> scope.launch { RadioBrowser.registerClick(station) } }
        }

        override fun onMediaMetadataChanged(metadata: MediaMetadata) {
            val title = metadata.title?.toString()?.trim()
            nowPlaying = title?.takeIf { it.isNotEmpty() && it != current?.name }
        }
    }

    private fun withController(context: Context, action: (MediaController) -> Unit) {
        controller?.let { return action(it) }
        pending += action
        if (connecting) return
        connecting = true
        val appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, RadioPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            connecting = false
            val built = runCatching { future.get() }.getOrNull()
            if (built == null) {
                hasError = true
                pending.clear()
                return@addListener
            }
            controller = built
            built.addListener(listener)
            isPlaying = built.isPlaying
            pending.toList().forEach { it(built) }
            pending.clear()
        }, ContextCompat.getMainExecutor(appContext))
    }

    /** Plays [station]; [list] (the list it was picked from) feeds the previous/next buttons. */
    fun play(context: Context, station: RadioStation, list: List<RadioStation> = listOf(station)) {
        val stations = if (list.any { it.id == station.id }) list else listOf(station)
        queue = stations
        current = station
        nowPlaying = null
        hasError = false
        isBuffering = true
        withController(context) { player ->
            player.setMediaItems(stations.map(::toMediaItem), stations.indexOfFirst { it.id == station.id }, 0L)
            player.prepare()
            player.play()
        }
    }

    fun togglePlayPause(context: Context) = withController(context) { player ->
        when {
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_IDLE || hasError -> {
                hasError = false
                player.prepare()
                player.play()
            }
            else -> player.play()
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun next(context: Context) = withController(context) { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }

    fun previous(context: Context) = withController(context) {
        if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem()
    }

    fun stop() {
        sleepJob?.cancel()
        sleepAtMillis = null
        controller?.run {
            stop()
            clearMediaItems()
        }
        current = null
        nowPlaying = null
        isPlaying = false
        isBuffering = false
    }

    /** Stops the radio after [duration]; null cancels the timer. */
    fun sleepAfter(duration: Duration?) {
        sleepJob?.cancel()
        if (duration == null) {
            sleepAtMillis = null
            return
        }
        sleepAtMillis = System.currentTimeMillis() + duration.inWholeMilliseconds
        sleepJob = scope.launch {
            delay(duration)
            sleepAtMillis = null
            controller?.pause()
        }
    }

    private fun toMediaItem(station: RadioStation): MediaItem {
        val uri = Uri.parse(station.streamUrl)
        return MediaItem.Builder()
            .setMediaId(station.id)
            .setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setArtist(station.details.ifEmpty { null })
                    .setStation(station.name)
                    .setArtworkUri(station.favicon?.let(Uri::parse))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
    }
}
