package de.hoerraum

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal val Episode.downloadable get() = audio.startsWith("https://")

internal fun pendingEpisodes(episodes: List<Episode>, offline: Set<String>, active: Set<String>) =
    episodes.filter { it.downloadable && it.id !in offline && it.id !in active }.distinctBy { it.id }

private const val TAG = "hoerraum.audio"
private const val PREFIX = "$TAG."
private const val ID = "episode"
private const val PROGRESS = "progress"
internal const val WAITING = -1
internal const val UNKNOWN_LENGTH = -2

internal data class DownloadState(
    val active: Map<String, Int>,
    val failed: Set<String>,
    val finished: Set<java.util.UUID>,
)

internal fun downloadNetworkType(wifiOnly: Boolean): NetworkType =
    if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

internal fun downloadConstraints(wifiOnly: Boolean): Constraints =
    Constraints.Builder().setRequiredNetworkType(downloadNetworkType(wifiOnly)).build()

internal fun downloadRequest(episodeId: String, wifiOnly: Boolean): OneTimeWorkRequest =
    OneTimeWorkRequestBuilder<EpisodeDownloadWorker>()
        .setConstraints(downloadConstraints(wifiOnly))
        .setInputData(workDataOf(ID to episodeId))
        .addTag(TAG).addTag(PREFIX + episodeId).build()

/** WorkManager only gets episode IDs. Personal feed and enclosure links stay in Archive. */
internal class Downloads(context: Context) {
    private val manager = WorkManager.getInstance(context)

    fun enqueue(episode: Episode, wifiOnly: Boolean = false) {
        manager.enqueueUniqueWork(PREFIX + episode.id, ExistingWorkPolicy.KEEP, downloadRequest(episode.id, wifiOnly))
    }

    /** Reapplies network constraints to already queued or running transfers after a settings change. */
    fun reapply(ids: Collection<String>, wifiOnly: Boolean) {
        for (id in ids) {
            manager.enqueueUniqueWork(PREFIX + id, ExistingWorkPolicy.REPLACE, downloadRequest(id, wifiOnly))
        }
    }

    fun cancel(id: String) {
        manager.cancelUniqueWork(PREFIX + id)
    }

    val states = manager.getWorkInfosByTagFlow(TAG).map { jobs ->
        val active = linkedMapOf<String, Int>()
        val failed = mutableSetOf<String>()
        val finished = mutableSetOf<java.util.UUID>()
        for (job in jobs) {
            val id = job.tags.firstOrNull { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: continue
            if (job.state.isFinished) {
                finished += job.id
                if (job.state == WorkInfo.State.FAILED) failed += id
            } else {
                active[id] = if (job.state == WorkInfo.State.RUNNING) job.progress.getInt(PROGRESS, WAITING)
                    else WAITING
            }
        }
        DownloadState(active, failed - active.keys, finished)
    }

    suspend fun pendingIds() = states.first().active.keys
}

// Leave capacity for playback and catalogue refresh. A queued job can be cancelled independently.
private val transfers = Semaphore(2)

class EpisodeDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(ID) ?: return@withContext Result.failure()
        transfers.withPermit {
            val archive = Archive(applicationContext)
            try {
                val episode = archive.read().firstOrNull { it.id == id && it.downloadable }
                    ?: return@withPermit Result.failure()
                if (archive.file(id).isFile) return@withPermit Result.success()
                setProgress(workDataOf(PROGRESS to 0))
                var last = 0
                archive.download(episode) { percent ->
                    // Throttle database writes, particularly for large batches.
                    if (percent < 0 || percent >= last + 5) {
                        setProgress(workDataOf(PROGRESS to percent))
                        last = percent
                    }
                }
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.net.SocketTimeoutException) {
                if (runAttemptCount < 2) Result.retry() else Result.failure()
            } catch (_: IOException) {
                Result.failure()
            } catch (_: IllegalArgumentException) {
                Result.failure()
            }
        }
    }
}
