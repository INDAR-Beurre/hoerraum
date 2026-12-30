package de.hoerraum

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal const val BACKGROUND_REFRESH_HOURS = 4L
private const val LOG_TAG = "HoerraumSync"

/** Runs without an Activity. The FAZ+ WebView is never involved. */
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
        live?.let { return join(context, it) }
        val archive = Archive(context)
        val batch = fetchCatalog(archive)
        val owner = commit.withLock {
            live ?: return batch.persist(context, archive)
        }
        // The app opened while the worker was fetching. Join its refresh instead
        // of writing a stale subscription list over the user's changes.
        return join(context, owner)
    }

    private suspend fun join(context: Context, owner: Library): Boolean {
        val before = owner.shelf()
        val done = owner.refreshForWorker()
        // Whoever is looking at the lists sees it there.
        if (!owner.visible) News.post(context, newEpisodes(before, owner.shelf(), owner.following, System.currentTimeMillis()))
        return done
    }

    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB) != null) return
        // Up to 2.0.1 this ran as unique work.
        WorkManager.getInstance(context).cancelUniqueWork("hoerraum.catalog-refresh")
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, CatalogRefreshService::class.java))
            .setPeriodic(TimeUnit.HOURS.toMillis(BACKGROUND_REFRESH_HOURS))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(TimeUnit.MINUTES.toMillis(15), JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .build())
    }

    // Far above the numbers WorkManager gives its own jobs, which count up from zero.
    private const val JOB = 2_000_000_000
}

/**
 * A plain job, not WorkManager. An app swiped out of the recent apps counts as stopped by its user, and
 * WorkManager then cancels and restarts its jobs the next time one of them starts the process. The refresh
 * went on without a job behind it, and Android froze it halfway.
 */
class CatalogRefreshService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            val updated = try {
                CatalogRefresh.update(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            jobFinished(params, !updated)
        }
        return true
    }

    /** Out of network or time: try again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

private data class CatalogBatch(
    val shows: List<Show>,
    val subscriptions: List<Show>,
    val feeds: List<List<Episode>>,
    val listings: Map<Show, Listing>,
    val feedsComplete: Boolean,
) {
    suspend fun persist(context: Context, archive: Archive): Boolean {
        val prefs = archive.prefs
        // A subscription may have changed during a brief visit to the app.
        if (subscriptions != restoreSubscriptions(prefs.getString("rss", null), shows)) return false
        val current = restoreShows(prefs.getString("shows", null))
        val directory = mergeShows(current, shows)
        val old = archive.read()
        val listed = listings.keys.associate { it.name to archive.cachedListing(it)?.episodes.orEmpty() }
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
        News.post(context, newEpisodes(Shelf(old, listed),
            Shelf(merged, listings.entries.associate { it.key.name to it.value.episodes }),
            archive.ids("following"), System.currentTimeMillis()))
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
