package de.hoerraum

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.flow.MutableStateFlow

/** Relative deadlines use monotonic time and survive closing the player UI. */
object SleepTimer {
    const val END_OF_EPISODE = -1L
    val deadline = MutableStateFlow(0L)
    fun set(minutes: Int) {
        deadline.value = when {
            minutes < 0 -> END_OF_EPISODE
            minutes == 0 -> 0L
            else -> SystemClock.elapsedRealtime() + minutes * 60_000L
        }
    }
}

// End-of-episode timers are driven by player events, not wall-clock polling.
internal fun nextWakeup(now: Long, lastSave: Long, playing: Boolean, deadline: Long): Long? {
    val checkpoint = if (playing) (4000 - (now - lastSave)).coerceAtLeast(1L) else Long.MAX_VALUE
    val timer = if (deadline > 0) (deadline - now).coerceAtLeast(1L) else Long.MAX_VALUE
    return minOf(checkpoint, timer).takeUnless { it == Long.MAX_VALUE }
}

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService(), Player.Listener {
    private lateinit var session: MediaSession
    private lateinit var archive: Archive
    private lateinit var player: ExoPlayer
    private lateinit var voiceBoost: VoiceBoostProcessor
    private val handler = Handler(Looper.getMainLooper())
    private var lastSave = 0L

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val until = SleepTimer.deadline.value
            if (until > 0 && now >= until) {
                SleepTimer.set(0)
                player.pause()
            }
            if (now - lastSave >= 4000 && player.isPlaying) {
                checkpoint()
                lastSave = now
            }
            val next = nextWakeup(now, lastSave, player.isPlaying, SleepTimer.deadline.value)
            if (next != null) handler.postDelayed(this, next)
        }
    }

    override fun onCreate() {
        super.onCreate()
        archive = Archive(this)
        val http = OkHttpDataSource.Factory(podcastClient).setUserAgent("Hoerraum/${BuildConfig.VERSION_NAME} Android")
        voiceBoost = VoiceBoostProcessor(archive.prefs.getBoolean("voiceBoost", false))
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParameters: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
                    .setAudioProcessors(arrayOf(voiceBoost))
                    .build()
        }
        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            // Keeps Wi-Fi up as well: a stream must not stall because the screen went dark.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .build().apply {
                setPlaybackSpeed(archive.prefs.getFloat("speed", 1f))
                skipSilenceEnabled = archive.prefs.getBoolean("silence", false)
                addListener(this@PlaybackService)
            }
        session = MediaSession.Builder(this, player)
            .setSessionActivity(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            // Speech is rewound and skipped, not changed track by track.
            .setMediaButtonPreferences(listOf(
                CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10).setDisplayName("10 Sekunden zurück")
                    .setPlayerCommand(Player.COMMAND_SEEK_BACK).setSlots(CommandButton.SLOT_BACK).build(),
                CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30).setDisplayName("30 Sekunden vor")
                    .setPlayerCommand(Player.COMMAND_SEEK_FORWARD).setSlots(CommandButton.SLOT_FORWARD).build()))
            .setCallback(HeadsetKeys)
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) })
        live = this
    }

    /** The track keys on headphones and in cars skip within the episode, like the buttons on screen. */
    private object HeadsetKeys : MediaSession.Callback {
        override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
            val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
            if (key.keyCode != KeyEvent.KEYCODE_MEDIA_NEXT && key.keyCode != KeyEvent.KEYCODE_MEDIA_PREVIOUS) return false
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                if (key.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) session.player.seekForward() else session.player.seekBack()
            }
            return true
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    /** When the running stretch of listening was last counted, or 0 while nothing plays. */
    private var heardAt = 0L

    private fun checkpoint() {
        val now = SystemClock.elapsedRealtime()
        if (heardAt > 0) ListeningWeek.add(this, now - heardAt)
        heardAt = if (player.isPlaying) now else 0L
        val id = player.currentMediaItem?.mediaId ?: return
        val ended = player.playbackState == Player.STATE_ENDED
        archive.prefs.edit().putLong("time.$id", if (ended) 0 else player.currentPosition)
            .putBoolean("done.$id", ended).apply()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val id = oldPosition.mediaItem?.mediaId ?: return
        if (newPosition.mediaItem?.mediaId == id) return
        val ended = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        archive.prefs.edit().putLong("time.$id", if (ended) 0L else oldPosition.positionMs)
            .putBoolean("done.$id", ended).apply()
        if (ended && SleepTimer.deadline.value == SleepTimer.END_OF_EPISODE) {
            SleepTimer.set(0)
            player.pause()
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val id = mediaItem?.mediaId ?: return
        archive.save("history", (listOf(id) + archive.ids("history")).distinct().take(100))
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val resumed = archive.prefs.getLong("time.$id", 0)
            if (resumed > 0) player.seekTo(resumed)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
            val ids = (player.currentMediaItemIndex until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
            archive.save("playlist", ids)
        }
        if (player.playbackState == Player.STATE_ENDED && SleepTimer.deadline.value == SleepTimer.END_OF_EPISODE) {
            SleepTimer.set(0)
        }
        if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY)) {
            checkpoint()
            lastSave = SystemClock.elapsedRealtime()
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }

    override fun onDestroy() {
        checkpoint()
        live = null
        SleepTimer.set(0)
        handler.removeCallbacksAndMessages(null)
        player.removeListener(this)
        player.release()
        session.release()
        super.onDestroy()
    }

    companion object {
        // Same-process preference, outside the standard transport commands.
        private var live: PlaybackService? = null
        fun setVoiceBoost(value: Boolean) { live?.voiceBoost?.enabled = value }
        fun skipSilence(value: Boolean) { live?.player?.skipSilenceEnabled = value }
        fun extendTimer(minutes: Int) {
            val until = SleepTimer.deadline.value
            if (until <= 0) return
            SleepTimer.deadline.value = until + minutes * 60_000L
            wake()
        }
        fun timer(minutes: Int) {
            SleepTimer.set(minutes)
            wake()
        }
        private fun wake() {
            live?.run {
                handler.removeCallbacks(tick)
                handler.post(tick)
            }
        }
    }
}
