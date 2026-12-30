package de.hoerraum

import android.content.pm.PackageManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.widget.Toast
import androidx.media3.cast.Cast
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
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
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
class PlaybackService : MediaLibraryService(), Player.Listener {
    private lateinit var session: MediaLibrarySession
    private lateinit var archive: Archive
    /** The phone's own player. */
    private lateinit var phone: ExoPlayer
    /** Whatever plays right now: the phone, or a speaker in the Wi-Fi. */
    private lateinit var player: Player
    private lateinit var calls: LibraryCalls
    private var handover: Handover? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
            if (casting) handover?.keep(player)
            val next = nextWakeup(now, lastSave, player.isPlaying, SleepTimer.deadline.value)
            if (next != null) handler.postDelayed(this, next)
            stayAwake()
        }
    }

    private val casting get() = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

    /** The phone may doze while a speaker plays. A running sleep timer has to wake up in time all the same. */
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Hoerraum:timer").apply { setReferenceCounted(false) }
    }

    private fun stayAwake() {
        val left = SleepTimer.deadline.value - SystemClock.elapsedRealtime()
        if (casting && left > 0 && player.isPlaying) awake.acquire(left + 5_000) else if (awake.isHeld) awake.release()
    }

    /** The speaker took the connection but never reported an episode. */
    private val stranded = Runnable {
        if (!casting || player.mediaItemCount > 0) return@Runnable
        say(tr(R.string.cast_unplayable))
        Cast.getSingletonInstance(this).endCurrentSession(true)
    }
    /** A speaker starts every new list at normal speed. */
    private var rateDue = false

    private fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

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
        phone = ExoPlayer.Builder(this, renderers)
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
            }
        player = if (Speakers.wanted(this)) reaching() else phone
        player.addListener(this)
        calls = LibraryCalls(applicationContext, archive, scope)
        session = MediaLibrarySession.Builder(this, player, calls)
            .setSessionActivity(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setMediaButtonPreferences(calls.buttons(player))
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) })
        archive.prefs.registerOnSharedPreferenceChangeListener(changes)
        live = this
        spoken = Words.locale.toLanguageTag()
    }

    /** The phone's player with a way to the speakers. */
    private fun reaching(): Player {
        Speakers.start(this)
        val moves = Handover(::atHome, { archive.prefs.getFloat("speed", 1f) }, {
            say(tr(R.string.own_phone_only))
            handler.post { Cast.getSingletonInstance(this).endCurrentSession(true) }
        }) { remote ->
            handler.removeCallbacks(stranded)
            rateDue = remote
            if (remote) handler.postDelayed(stranded, 25_000)
        }
        handover = moves
        return CastPlayer.Builder(this).setLocalPlayer(phone)
            .setRemotePlayer(RemoteCastPlayer.Builder(this).setMediaItemConverter(CastItems())
                .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(30_000).build())
            .setTransferCallback(moves).build()
    }

    /** The download, if there is one by now, else the stream. */
    private fun atHome(item: MediaItem): MediaItem {
        val file = archive.file(item.mediaId)
        val at = if (file.isFile) Uri.fromFile(file) else Origins[item.mediaId]?.audio?.let(Uri::parse) ?: return item
        return item.buildUpon().setUri(at).setMimeType(null).build()
    }

    /** What the car shows follows what changes here or in the app. */
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when {
            key == null -> Unit
            key == "saved" -> { tell(Places.SAVED, Places.LIBRARY); dress() }
            key == "speed" -> dress()
            key == "upnext" -> tell(Places.QUEUE, Places.LIBRARY)
            key == "history" -> tell(Places.HISTORY, Places.LIBRARY)
            key == "following" -> tell(Places.TODAY, Places.SHOWS)
            key.startsWith("done.") -> tell(Places.TODAY)
            // The list itself is written just after the time.
            key == "refresh" -> handler.postDelayed({ tell(Places.TODAY, Places.SHOWS) }, 2_000)
        }
    }

    private fun tell(vararg places: String) = places.forEach {
        if (session.getSubscribedControllers(it).isNotEmpty()) session.notifyChildrenChanged(it, Int.MAX_VALUE, null)
    }

    /** Another language: the car reads its pages and buttons again. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val now = Words.locale.toLanguageTag()
        if (now == spoken) return
        spoken = now
        tell(Places.ROOT, Places.TODAY, Places.SHOWS, Places.LIBRARY)
        dress()
    }
    private var spoken = ""

    private fun dress() = session.setMediaButtonPreferences(calls.buttons(player))

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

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
        dress()
        if (player.playWhenReady) remember(id)
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val resumed = archive.prefs.getLong("time.$id", 0)
            if (resumed > 0) player.seekTo(resumed)
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val now = SystemClock.elapsedRealtime()
        if (playWhenReady) {
            player.currentMediaItem?.mediaId?.let(::remember)
            if (!again) wantedAt = now
            again = false
        } else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS && now - wantedAt < 1_500 && isCar) {
            wantedAt = 0L
            handler.postDelayed({ if (!player.playWhenReady) { again = true; player.play() } }, 600)
        }
    }

    /**
     * A car that is still starting up may take longer to allow the sound than Android waits, which then counts as a no.
     * So it is asked a second time, once.
     */
    private var wantedAt = 0L
    private var again = false
    private val isCar by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) }

    /** What only lies ready in the car has not been listened to. */
    private fun remember(id: String) = archive.save("history", (listOf(id) + archive.ids("history")).distinct().take(100))

    override fun onEvents(player: Player, events: Player.Events) {
        if (casting) {
            if (player.mediaItemCount > 0) {
                handler.removeCallbacks(stranded)
                handover?.keep(player)
                if (rateDue && player.playbackState == Player.STATE_READY) {
                    rateDue = false
                    val speed = archive.prefs.getFloat("speed", 1f)
                    if (abs(player.playbackParameters.speed - speed) > .01f) player.setPlaybackSpeed(speed)
                }
            }
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) rateDue = true
        }
        // A speaker that is still loading has an empty list. That is not what was on.
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION) && (!casting || player.mediaItemCount > 0)) {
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
        archive.prefs.unregisterOnSharedPreferenceChangeListener(changes)
        scope.cancel()
        SleepTimer.set(0)
        handler.removeCallbacksAndMessages(null)
        if (awake.isHeld) awake.release()
        player.removeListener(this)
        session.release()
        // Releases the phone's player as well.
        player.release()
        super.onDestroy()
    }

    companion object {
        // Same-process preference, outside the standard transport commands.
        private var live: PlaybackService? = null
        fun setVoiceBoost(value: Boolean) { live?.voiceBoost?.enabled = value }
        fun skipSilence(value: Boolean) { live?.phone?.skipSilenceEnabled = value }
        /** The first wish for a speaker. What plays goes on, only behind another door. */
        fun reachSpeakers() {
            live?.run {
                if (player !== phone) return
                player.removeListener(this)
                player = reaching()
                player.addListener(this)
                session.player = player
            }
        }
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
