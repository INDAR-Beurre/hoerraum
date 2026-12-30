package de.hoerraum

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat

/** Expose the embedded player's actual transport state to Android. No account data crosses IPC. */
class PublisherKeepAliveService : Service() {
    private lateinit var media: MediaSession
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { if (owner?.playing != true) stopSelf() }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.plus_playback), NotificationManager.IMPORTANCE_LOW)
        )
        media = MediaSession(this, "FAZ+").apply {
            setSessionActivity(PendingIntent.getActivity(this@PublisherKeepAliveService, 0,
                Intent(this@PublisherKeepAliveService, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            // The page of an article has nothing to search. Spoken wishes go to the app's own player.
            @android.annotation.SuppressLint("MissingOnPlayFromSearch")
            val calls = object : MediaSession.Callback() {
                override fun onPause() { owner?.request(false) }
                override fun onPlay() { owner?.request(true) }
                override fun onSeekTo(pos: Long) { owner?.seek(pos) }
                override fun onRewind() { owner?.skip(-10_000) }
                override fun onFastForward() { owner?.skip(30_000) }
                override fun onSkipToPrevious() { owner?.skip(-10_000) }
                override fun onSkipToNext() { owner?.skip(30_000) }
                override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                    if (action == BACK) owner?.skip(-10_000) else if (action == FORWARD) owner?.skip(30_000)
                }
                override fun onStop() { owner?.request(false) }
            }
            setCallback(calls)
        }
        live = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always satisfy the foreground contract, even if the user closed during startup.
        val current = owner
        val ep = current?.episode
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ep?.title ?: "FAZ+")
            .setContentText(ep?.show ?: "Hörraum")
            .setContentIntent(media.controller.sessionActivity)
            .setStyle(Notification.MediaStyle().setMediaSession(media.sessionToken))
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .build()
        startForeground(ID, notification)
        if (current == null) stopSelf(startId) else {
            media.isActive = true
            update(current)
        }
        return START_NOT_STICKY
    }

    private fun update(session: PublisherSession) {
        handler.removeCallbacks(expire)
        val ep = session.episode ?: return
        media.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, ep.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "FAZ+ · " + ep.show)
            .apply { if (session.durationMs > 0) putLong(MediaMetadata.METADATA_KEY_DURATION, session.durationMs) }
            .build())
        val active = session.playing
        val seek = if (session.durationMs > 0) PlaybackState.ACTION_SEEK_TO else 0L
        media.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or seek)
            .apply {
                if (session.durationMs > 0) {
                    addCustomAction(BACK, tr(R.string.back_10), androidx.media3.session.R.drawable.media3_icon_skip_back_10)
                    addCustomAction(FORWARD, tr(R.string.forward_30), androidx.media3.session.R.drawable.media3_icon_skip_forward_30)
                }
            }
            .setState(if (active) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                if (session.durationMs > 0) session.positionMs else PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                if (active) session.rate else 0f)
            .build())
        if (!active) handler.postDelayed(expire, 60_000)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(expire)
        if (live === this) live = null
        media.release()
        super.onDestroy()
    }

    companion object {
        private const val BACK = "back"
        private const val FORWARD = "forward"
        private const val CHANNEL = "faz_plus_playback"
        private const val ID = 4101
        // All access runs on the main thread. The session holds no View or Activity.
        private var live: PublisherKeepAliveService? = null
        private var owner: PublisherSession? = null

        fun sync(context: Context, session: PublisherSession): Boolean {
            if (owner === session && live != null) {
                live?.update(session)
                return true
            }
            if (!session.playing) return true
            owner = session
            return try {
                ContextCompat.startForegroundService(context, Intent(context, PublisherKeepAliveService::class.java))
                true
            } catch (_: IllegalStateException) {
                owner = null
                false
            } catch (_: SecurityException) {
                owner = null
                false
            }
        }

        fun release(session: PublisherSession) {
            if (owner !== session) return
            owner = null
            // A queued start will promote and immediately stop itself in onStartCommand.
            live?.stopSelf()
        }
    }
}
