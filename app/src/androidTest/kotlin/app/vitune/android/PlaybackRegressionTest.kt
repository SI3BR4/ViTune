package app.vitune.android

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.vitune.android.preferences.PlayerPreferences
import app.vitune.android.service.PlayerService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Exercises the actual app service and ExoPlayer using synthetic audio, without network requests. */
@RunWith(AndroidJUnit4::class)
class PlaybackRegressionTest {
    @Test fun endOfTrackAdvancesAndSingletonQueueDoesNotLoop() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
        fun await(message: String, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10000
            do {
                var success = false
                main { success = condition() }
                if (success) return
                SystemClock.sleep(30)
            } while (SystemClock.elapsedRealtime() < deadline)
            fail(message)
        }

        val saved = listOf(PlayerPreferences.trackLoopEnabled, PlayerPreferences.queueLoopEnabled,
            PlayerPreferences.persistentQueue, PlayerPreferences.skipSilence,
            PlayerPreferences.stopOnMinimumVolume, PlayerPreferences.handleAudioFocus)
        main {
            PlayerPreferences.trackLoopEnabled = false
            PlayerPreferences.queueLoopEnabled = true
            PlayerPreferences.persistentQueue = false
            PlayerPreferences.skipSilence = false
            PlayerPreferences.stopOnMinimumVolume = false
            PlayerPreferences.handleAudioFocus = false
        }
        val audio = File(context.cacheDir, "playback-regression.wav")
        // Two seconds of generated PCM; no personal songs or external URLs in the fixture.
        val samples = 16000
        val buffer = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + samples * 2)
        buffer.put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        buffer.putInt(8000).putInt(16000).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { buffer.putShort((if (it % 20 < 10) 500 else -500).toShort()) }
        audio.writeBytes(buffer.array())
        val connected = CountDownLatch(1)
        // Android 15 rejects audio focus for background apps. Keep the real activity foreground.
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        lateinit var binder: PlayerService.Binder
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binder = service as PlayerService.Binder
                connected.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val bound = context.bindService(Intent(context, PlayerService::class.java), connection, Context.BIND_AUTO_CREATE)
        try {
            assertTrue("Playback service did not bind", bound && connected.await(10, TimeUnit.SECONDS))
            fun item(id: String) = MediaItem.Builder().setMediaId("local:test-$id")
                .setUri(android.net.Uri.fromFile(audio)).setCustomCacheKey("local:test-$id").build()
            val first = item("first")
            val next = item("next")
            val transitions = mutableListOf<Pair<String?, Int>>()
            main {
                binder.stopRadio()
                binder.player.stop()
                // The navigation test may have created this service before our preferences changed.
                binder.player.setAudioAttributes(binder.player.audioAttributes, false)
                binder.player.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        transitions.add(mediaItem?.mediaId to reason)
                    }
                })
                binder.player.setMediaItems(listOf(first, next))
                binder.player.prepare()
                binder.player.play()
            }
            await("First track did not prepare") { binder.player.playbackState == Player.STATE_READY }
            await("Playback did not start") { binder.player.isPlaying }
            main { binder.player.seekTo(1750) }
            await("End of first track did not advance") {
                transitions.any { it.first == next.mediaId && it.second == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO }
            }
            main {
                assertEquals(Player.REPEAT_MODE_ALL, binder.player.repeatMode)
                binder.player.pause()
                binder.player.setMediaItem(first)
                binder.player.prepare()
            }
            await("Singleton track did not prepare") { binder.player.playbackState == Player.STATE_READY }
            main {
                assertEquals("Queue loop repeated a single track", Player.REPEAT_MODE_OFF, binder.player.repeatMode)
                binder.player.seekTo(1750)
                binder.player.play()
            }
            await("Singleton track restarted instead of ending") { binder.player.playbackState == Player.STATE_ENDED }
            main {
                transitions.clear()
                PlayerPreferences.trackLoopEnabled = true
            }
            await("Explicit repeat was not applied") { binder.player.repeatMode == Player.REPEAT_MODE_ONE }
            main {
                binder.player.seekTo(1750)
                binder.player.play()
            }
            await("Explicit track repeat stopped working") {
                transitions.any { it.first == first.mediaId && it.second == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT }
            }
        } finally {
            main {
                if (connected.count == 0L) {
                    binder.stopRadio()
                    binder.player.stop()
                    binder.player.clearMediaItems()
                }
                PlayerPreferences.trackLoopEnabled = saved[0]
                PlayerPreferences.queueLoopEnabled = saved[1]
                PlayerPreferences.persistentQueue = saved[2]
                PlayerPreferences.skipSilence = saved[3]
                PlayerPreferences.stopOnMinimumVolume = saved[4]
                PlayerPreferences.handleAudioFocus = saved[5]
            }
            if (bound) context.unbindService(connection)
            scenario.close()
            audio.delete()
        }
    }
}
