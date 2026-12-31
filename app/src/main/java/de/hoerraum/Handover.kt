package de.hoerraum

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.PlayerTransferState
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem
import java.util.concurrent.ConcurrentHashMap

private const val COVER = "cover"
internal const val EXTRA_SHOW = "de.hoerraum.SHOW"

/** An episode for the player. Where it comes from travels in the request, and [Origins] takes it out again. */
internal fun playItem(context: Context, ep: Episode, at: Uri, cover: String): MediaItem {
    val showName = if (ep.local) "" else ep.show
    val meta = MediaMetadata.Builder().setTitle(ep.title).setArtist(ep.origin)
        // Or the file fills in its own, which is the name of the show once more.
        .setAlbumTitle("")
        .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
        .setExtras(Bundle().apply { putString(EXTRA_SHOW, showName) })
    // Not the address on the web: a car cannot open it, and a private feed's should not get around.
    Covers.uri(context, cover)?.let(meta::setArtworkUri)
    return MediaItem.Builder().setMediaId(ep.id).setUri(at).setMediaMetadata(meta.build())
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(ep.audio))
            .setExtras(Bundle().apply {
                putString(COVER, cover)
                putString(EXTRA_SHOW, showName)
            }).build()).build()
}

/**
 * The public address of what plays, which a speaker needs where the phone plays the downloaded file.
 * Kept out of the session: a private feed's address can carry a token, and other apps can read the session.
 */
internal object Origins {
    class Origin(val audio: String, val cover: String, val show: String = "")
    private val known = ConcurrentHashMap<String, Origin>()
    operator fun get(id: String) = known[id]

    fun take(item: MediaItem): MediaItem {
        val audio = item.requestMetadata.mediaUri ?: return item
        val extras = item.requestMetadata.extras
        known[item.mediaId] = Origin(
            audio.toString(),
            extras?.getString(COVER).orEmpty(),
            extras?.getString(EXTRA_SHOW).orEmpty(),
        )
        return item.buildUpon().setRequestMetadata(MediaItem.RequestMetadata.EMPTY).build()
    }
}

/** Show name of a playing [MediaItem], or null for local recordings or unknown items. */
internal fun mediaItemShow(item: MediaItem?): String? {
    if (item == null) return null
    val extra = item.mediaMetadata.extras?.getString(EXTRA_SHOW)
    if (extra != null) return extra.takeIf { it.isNotBlank() }
    return Origins[item.mediaId]?.show?.takeIf { it.isNotBlank() }
}

internal fun audioType(address: String) = when (address.substringBefore('?').substringAfterLast('.').lowercase()) {
    "m4a", "mp4", "m4b" -> "audio/mp4"
    "aac" -> "audio/aac"
    "ogg", "oga", "opus" -> "audio/ogg"
    "wav" -> "audio/wav"
    else -> "audio/mpeg"
}

/** What a speaker is told: always the public address, never a file on this phone. */
@OptIn(UnstableApi::class)
internal class CastItems : MediaItemConverter {
    private val plain = DefaultMediaItemConverter()
    override fun toMediaItem(item: MediaQueueItem): MediaItem = plain.toMediaItem(item)
    override fun toMediaQueueItem(item: MediaItem): MediaQueueItem = plain.toMediaQueueItem(outward(item))

    companion object {
        fun address(item: MediaItem) = Origins[item.mediaId]?.audio ?: item.localConfiguration?.uri?.toString().orEmpty()
        fun fits(item: MediaItem) = address(item).startsWith("https://")
        fun outward(item: MediaItem): MediaItem {
            val address = address(item)
            val cover = Origins[item.mediaId]?.cover.orEmpty()
            val meta = item.mediaMetadata.buildUpon()
            meta.setArtworkUri(cover.takeIf { it.startsWith("https://") }?.let(Uri::parse))
            return item.buildUpon().setUri(address).setMimeType(audioType(address)).setMediaMetadata(meta.build()).build()
        }
    }
}

/** What goes along when the sound moves. [index] is -1 if the episode that plays cannot go. */
internal class Moving<T>(val items: List<T>, val index: Int)

internal fun <T> movable(items: List<T>, current: Int, fits: (T) -> Boolean): Moving<T> {
    val here = items.getOrNull(current)
    if (here == null || !fits(here)) return Moving(emptyList(), -1)
    return Moving(items.filter(fits), items.take(current).count(fits))
}

/** Carries queue, place and speed from the phone to a speaker and back. */
@OptIn(UnstableApi::class)
internal class Handover(
    /** Where this phone finds the episode: the download if there is one. */
    private val home: (MediaItem) -> MediaItem,
    private val speed: () -> Float,
    private val refused: () -> Unit,
    private val away: (Player) -> Boolean = { it is RemoteCastPlayer },
    private val moved: (remote: Boolean) -> Unit,
) : CastPlayer.TransferCallback {
    /** The last full picture. A speaker that was switched off forgets everything at once. */
    private var kept: PlayerTransferState? = null
    private var goesOnUntil = 0L

    fun keep(player: Player) {
        if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) kept = PlayerTransferState.fromPlayer(player)
    }

    override fun transferState(source: Player, target: Player) {
        val state = PlayerTransferState.fromPlayer(source).takeIf { it.mediaItems.isNotEmpty() && it.currentMediaItemIndex != C.INDEX_UNSET } ?: kept
        val remote = away(target)
        moved(remote)
        if (state == null) return
        val next = state.buildUpon().setPlaybackParameters(PlaybackParameters(speed()))
        if (remote) {
            val going = movable(state.mediaItems, state.currentMediaItemIndex, CastItems::fits)
            kept = state
            if (going.index < 0) {
                kept = state.buildUpon().setPlayWhenReady(false).build()
                return refused()
            }
            next.setMediaItems(going.items).setCurrentMediaItemIndex(going.index).setPlayWhenReady(state.playWhenReady || SystemClock.elapsedRealtime() < goesOnUntil)
            goesOnUntil = 0L
        } else {
            // From one speaker to the next it only passes through here, silently.
            val goesOn = state.playWhenReady && Speakers.movesOn()
            goesOnUntil = if (goesOn) SystemClock.elapsedRealtime() + 15_000 else 0L
            next.setMediaItems(state.mediaItems.map(home))
                .setPlayWhenReady(state.playWhenReady && !goesOn && Speakers.wantsHome())
        }
        next.build().setToPlayer(target)
    }
}
