package de.hoerraum

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import java.util.concurrent.TimeUnit

/** What the library knew at one moment: the feeds, and the FAZ+ listing of each show. */
internal class Shelf(val episodes: List<Episode>, val plus: Map<String, List<PublisherEpisode>>)

internal data class Fresh(val show: String, val title: String, val date: Long, val plus: Boolean)

private val recent = TimeUnit.DAYS.toMillis(3)

/**
 * What a refresh brought for the shows someone follows, newest first. A show seen for the first time has
 * no news, and an episode that is both public and in FAZ+ is told once, whichever comes first.
 */
internal fun newEpisodes(before: Shelf, after: Shelf, following: Collection<String>, now: Long): List<Fresh> =
    following.distinct().flatMap { show ->
        val known = before.episodes.filter { it.show == show && !it.local }
        val ids = known.mapTo(hashSetOf()) { it.id }
        val oldest = known.minOfOrNull { it.date } ?: Long.MAX_VALUE
        val listed = before.plus[show].orEmpty()
        val public = after.episodes.filter { episode ->
            episode.show == show && !episode.preview && episode.audio.isNotBlank() && !episode.local &&
                episode.id !in ids && episode.date > maxOf(oldest, now - recent) &&
                listed.none { matchingFeedEpisode(it, listOf(episode)) != null }
        }.map { Fresh(show, it.title, it.date, plus = false) }

        val pages = listed.mapTo(hashSetOf()) { it.page }
        val listing = after.plus[show].orEmpty()
        // Listings carry no dates. What moved up from below the last known episode is old.
        val end = listing.indexOfLast { it.page in pages }
        val plus = listing.take(end.coerceAtLeast(0)).filter { episode ->
            episode.page !in pages && matchingFeedEpisode(episode, after.episodes) == null
        }.map { Fresh(show, it.title, now, plus = true) }
        plus + public.sortedByDescending { it.date }
    }

/** Tells about new episodes. Android's own switches for the app and the channel have the last word. */
internal object News {
    const val ACTION = "de.hoerraum.SHOW"
    const val SHOW = "show"
    private const val CHANNEL = "episodes"

    fun wanted(context: Context) = Archive(context).prefs.getBoolean("news", true)

    fun permitted(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return permitted(context) && manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun post(context: Context, fresh: List<Fresh>) {
        if (fresh.isEmpty() || !wanted(context) || !allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.new_episodes), NotificationManager.IMPORTANCE_DEFAULT))
        for ((show, episodes) in fresh.groupBy { it.show }) {
            val open = Intent(context, MainActivity::class.java).setAction(ACTION).putExtra(SHOW, show)
                // Extras alone don't tell two pending intents apart.
                .setData(Uri.fromParts("hoerraum", show, null))
            val note = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6B35D8.toInt())
                .setContentTitle(show)
                .setContentText(episodes.first().title)
                .setStyle(if (episodes.size == 1) Notification.BigTextStyle().bigText(episodes.first().title)
                    else Notification.InboxStyle().also { style -> episodes.take(5).forEach { style.addLine(it.title) } })
                .setWhen(episodes.first().date).setShowWhen(true)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            if (episodes.first().plus) note.setSubText("FAZ+")
            manager.notify(show, 1, note.build())
        }
    }

    fun settings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
}

/** Asks for the permission. Once Android no longer shows its question, [insist] leads to the settings instead. */
@Composable
internal fun rememberNewsRequest(lib: Library, insist: Boolean): () -> Unit {
    val activity = LocalActivity.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        lib.checkNews()
        if (!granted && insist && activity?.explains() == false) News.settings(activity)
    }
    return {
        if (activity != null) {
            if (Build.VERSION.SDK_INT >= 33 && !News.permitted(activity)) request.launch(Manifest.permission.POST_NOTIFICATIONS)
            else if (insist) News.settings(activity)
        }
    }
}

private fun Activity.explains() =
    Build.VERSION.SDK_INT >= 33 && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
