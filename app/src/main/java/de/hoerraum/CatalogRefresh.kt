package de.hoerraum

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal const val BACKGROUND_REFRESH_HOURS = 4L
private const val BACKGROUND_WORK = "hoerraum.catalog-refresh"
private const val LOG_TAG = "HoerraumSync"

/** WorkManager schedules this without a running Activity. The FAZ+ WebView is never involved. */
object CatalogRefresh {
    // The worker and UI share one process. Hand off cache ownership before the first
    // read, and never hold the lock for a network request or block the main thread.
    private val commit = Mutex()
    @Volatile private var live: Library? = null

    internal suspend fun attach(library: Library) = commit.withLock { live = library }
    internal fun detach(library: Library) {
        if (live === library) live = null
    }

    internal suspend fun update(context: Context): Boolean {
        live?.let { return it.refreshForWorker() }
        val archive = Archive(context)
        val batch = fetchCatalog(archive)
        val owner = commit.withLock {
            live ?: return batch.persist(archive)
        }
        // The app opened while the worker was fetching. Join its refresh instead
        // of writing a stale subscription list over the user's changes.
        return owner.refreshForWorker()
    }

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<CatalogRefreshWorker>(
            BACKGROUND_REFRESH_HOURS, TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setInitialDelay(1, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BACKGROUND_WORK, ExistingPeriodicWorkPolicy.KEEP, request,
        )
    }
}

class CatalogRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val updated = try {
            CatalogRefresh.update(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (updated) Result.success() else Result.retry()
    }
}

private data class CatalogBatch(
    val shows: List<Show>,
    val subscriptions: List<Show>,
    val feeds: List<List<Episode>>,
    val listings: Map<Show, Listing>,
    val feedsComplete: Boolean,
) {
    suspend fun persist(archive: Archive): Boolean {
        val prefs = archive.prefs
        // A subscription may have changed during a brief visit to the app.
        if (subscriptions != restoreSubscriptions(prefs.getString("rss", null), shows)) return false
        val current = restoreShows(prefs.getString("shows", null))
        val directory = mergeShows(current, shows)
        val old = archive.read()
        val merged = backgroundMergedEpisodes(old, feeds.flatten(), subscriptions.mapTo(hashSetOf()) { it.name },
            backgroundPinnedIds(archive) + archive.pendingDownloads())
        if (merged != old) archive.write(merged)
        val cached = listings.count { (show, listing) ->
            try {
                if ((archive.cachedListing(show)?.fetched ?: 0L) < listing.fetched) archive.cacheListing(show, listing)
                true
            } catch (_: java.io.IOException) { false }
        }
        val editor = prefs.edit()
        if (directory != current) editor.putString("shows", encodeShows(directory))
        if (feedsComplete) editor.putLong("refresh", System.currentTimeMillis())
        editor.apply()
        Log.i(LOG_TAG, "Background refresh: " + feeds.size + " feeds, " + cached + " listings")
        // Directory lookup alone is insufficient if every feed failed.
        return feeds.isNotEmpty()
    }
}

private suspend fun fetchCatalog(archive: Archive): CatalogBatch = coroutineScope {
    val prefs = archive.prefs
    val restored = restoreShows(prefs.getString("shows", null))
    val subscriptions = restoreSubscriptions(prefs.getString("rss", null), restored)
    val following = archive.ids("following").toSet()
    val directory = listOf(::readDirectoryPages, ::readDirectoryFeeds).map { source ->
        async { backgroundAttempt { source() } }
    }.awaitAll()
    val candidates = directory.filterNotNull().flatten().filter { candidate ->
        subscriptions.none { it.name == candidate.name || it.feed == candidate.feed }
    }
    val shows = mergeShows(restored, candidates)
    val gate = Semaphore(3)
    val feedJobs = (shows + subscriptions).filter { it.feed.isNotEmpty() }.distinctBy { it.feed }
        .sortedBy { it.name !in following }.map { show ->
            async {
                gate.withPermit { backgroundAttempt { if (show.custom) readRss(show).episodes else readFeed(show) } }
            }
        }
    val pageJobs = shows.filter { it.page.isNotEmpty() && it.page != FAZ_PODCASTS }.distinctBy { it.page }
        .sortedBy { it.name !in following }.map { show ->
            async {
                gate.withPermit {
                    backgroundAttempt {
                        val entries = readPublisherEpisodes(show)
                        if (entries.isEmpty()) null else show to Listing(System.currentTimeMillis(), entries)
                    }
                }
            }
        }
    val feeds = feedJobs.awaitAll().filterNotNull().filter { it.isNotEmpty() }
    CatalogBatch(shows, subscriptions, feeds, pageJobs.awaitAll().filterNotNull().toMap(),
        feeds.size == feedJobs.size && directory.all { !it.isNullOrEmpty() })
}

private inline fun <T> backgroundAttempt(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** Preserve local imports and pinned episodes while replacing a refreshed show's recent feed. */
internal fun backgroundMergedEpisodes(
    old: List<Episode>,
    fresh: List<Episode>,
    activeSubscriptions: Set<String>,
    pinned: Set<String>,
): List<Episode> {
    fun keep(episode: Episode) = episode.id in pinned || episode.page.isNotEmpty() ||
        episode.audio.startsWith("content://") || episode.show in activeSubscriptions
    return mergeFeeds(old.filter(::keep), fresh.filter(::keep), pinned)
}

internal fun backgroundPinnedIds(archive: Archive): Set<String> {
    val ids = archive.ids("saved") + archive.ids("history") + archive.ids("upnext") +
        archive.ids("heard") + archive.ids("unheard") + archive.ids("playlist") + archive.files()
    val marks = archive.ids("marks").map { it.substringBefore(':') }
    return (ids + marks).toSet()
}
