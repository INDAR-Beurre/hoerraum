package de.hoerraum

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

internal fun enclosureDestination(base: String, location: String): String {
    if (location.isBlank() || location.length > 8192) return ""
    return runCatching { URI(base).resolve(location).toASCIIString().httpsOn("podigee-cdn.net") }
        .getOrDefault("")
}

// Podigee routes public MP3 requests through its CDN. Validate each hop before opening it.
internal fun openEnclosure(audio: String): HttpsURLConnection {
    var address = audio.httpsOn("podigee-cdn.net")
    repeat(5) {
        if (address.isEmpty()) throw IOException("Ungültige Audioadresse")
        val connection = URL(address).openConnection() as HttpsURLConnection
        var keep = false
        try {
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("User-Agent", "Hoerraum/${BuildConfig.VERSION_NAME} Android")
            connection.instanceFollowRedirects = false
            when (connection.responseCode) {
                200 -> {
                    keep = true
                    return connection
                }
                301, 302, 303, 307, 308 -> address = enclosureDestination(address,
                    connection.getHeaderField("Location").orEmpty())
                else -> throw IOException("Kein Audio")
            }
        } finally {
            if (!keep) connection.disconnect()
        }
    }
    throw IOException("Zu viele Weiterleitungen")
}

// Account URLs must never be accepted from Android shares.
internal const val FAZ_ACCOUNT = "https://abo.faz.net/login"
const val FAZ_PODCASTS = "https://www.faz.net/podcasts/"
const val OWN_RECORDINGS = "Eigene Audios"

val Episode.local: Boolean get() = audio.startsWith("content://")

private val sharedLink = Regex("""https://[^\s<>"]+""", RegexOption.IGNORE_CASE)

/** Never persist query strings, login URLs, fragment tokens, or arbitrary shared sites. */
fun publisherLink(text: String): String? {
    val raw = sharedLink
        .find(text.take(8192))?.value?.trimEnd('.', ',', ')', ']', '»') ?: return null
    val uri = runCatching { URI(raw) }.getOrNull() ?: return null
    if (uri.host?.lowercase() !in setOf("www.faz.net", "faz.net") || uri.userInfo != null ||
        uri.port !in setOf(-1, 443) || uri.rawPath.length > 1024) return null
    val path = uri.rawPath
    if (path.contains("..") || path.contains("//") || path.contains("%", true)) return null
    if (!path.startsWith("/podcasts/") && !path.startsWith("/aktuell/")) return null
    return "https://www.faz.net$path"
}

fun linkLabel(url: String): String {
    val words = url.trimEnd('/').substringAfterLast('/').substringBefore(".html")
        .replace(Regex("""-\d{6,}$"""), "").replace('-', ' ')
    return words.replaceFirstChar { it.uppercase() }.ifBlank { "FAZ.NET" }
}

private fun Episode.json() = JSONObject()
    .put("id", id).put("title", title).put("show", show)
    .put("audio", audio).put("art", art).put("page", page)
    .put("date", date).put("duration", duration).put("description", description)
    .put("transcript", transcript).put("preview", preview)

private fun JSONObject.episode() = Episode(
    getString("id"), getString("title"), getString("show"),
    getString("audio"), getString("art"), getString("page"),
    getLong("date"), getLong("duration"), optString("description"),
    optString("transcript"), optBoolean("preview")
)

class Archive(private val context: Context) {
    val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val cache = AtomicFile(File(context.filesDir, "library.json"))
    private val audioDir = File(context.filesDir, "episodes").apply { mkdirs() }
    fun file(id: String) = File(audioDir, "$id.mp3")
    fun captionsFile(id: String) = File(audioDir, "$id.vtt")
    fun location(ep: Episode) = file(ep.id).let { if (it.exists()) Uri.fromFile(it) else Uri.parse(ep.audio) }
    fun files(): Set<String> = audioDir.listFiles().orEmpty().filter { it.extension == "mp3" }
        .map { it.nameWithoutExtension }.toSet()

    fun captions(ep: Episode): List<Caption> {
        val local = captionsFile(ep.id)
        if (local.isFile && file(ep.id).isFile) {
            val stored = runCatching { parseCaptions(local.readText()) }.getOrNull()
            if (!stored.isNullOrEmpty()) return stored
        }
        return readCaptions(ep.transcript)
    }

    private fun cacheCaptions(ep: Episode) {
        val temp = File(audioDir, ep.id + ".vtt.part")
        try {
            val text = readVtt(ep.transcript)
            if (parseCaptions(text).isNotEmpty()) {
                temp.writeText(text)
                temp.renameTo(captionsFile(ep.id))
            }
        } finally { temp.delete() }
    }

    fun ids(key: String) = prefs.getString(key, "").orEmpty().split('\n').filter { it.isNotBlank() }
    fun save(key: String, ids: Collection<String>) =
        prefs.edit().putString(key, ids.joinToString("\n")).apply()

    private fun listingFile(show: Show) =
        AtomicFile(File(context.cacheDir, "catalog-" + show.page.trimEnd('/').substringAfterLast('/') + ".bin"))

    internal fun cachedListing(show: Show): Listing? = runCatching {
        DataInputStream(listingFile(show).openRead().buffered()).use { readListing(it, show) }
    }.getOrNull()

    internal fun cacheListing(show: Show, listing: Listing) {
        val file = listingFile(show)
        val stream = file.startWrite()
        try {
            val out = DataOutputStream(stream.buffered())
            writeListing(out, show, listing)
            out.flush()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun read(): List<Episode> = runCatching {
        val array = JSONArray(cache.readFully().toString(Charsets.UTF_8))
        List(array.length()) { array.getJSONObject(it).episode() }
    }.getOrDefault(emptyList())

    fun write(data: List<Episode>) {
        val bytes = JSONArray(data.map { it.json() }).toString().toByteArray()
        val out = cache.startWrite()
        try {
            out.write(bytes)
            cache.finishWrite(out)
        } catch (e: Exception) {
            cache.failWrite(out)
            throw e
        }
    }

    /** Download only an RSS enclosure. A partial response must never appear in the library. */
    suspend fun download(ep: Episode, progress: suspend (Int) -> Unit) {
        if (ep.page.isEmpty()) {
            podcastClient.newCall(podcastRequest(ep.audio)).execute().use { response ->
                val body = response.body ?: throw IOException()
                if (response.code != 200) throw IOException()
                saveAudio(ep, body.contentType()?.toString(), body.contentLength(), body.byteStream(), progress)
            }
        } else {
            val connection = openEnclosure(ep.audio)
            try {
                saveAudio(ep, connection.contentType, connection.contentLengthLong, connection.inputStream, progress)
            } finally { connection.disconnect() }
        }
    }

    private suspend fun saveAudio(ep: Episode, contentType: String?, total: Long, stream: java.io.InputStream,
                                  progress: suspend (Int) -> Unit) {
        val part = File(audioDir, ep.id + ".part")
        try {
            val mime = contentType.orEmpty().substringBefore(';').trim().lowercase()
            if (!mime.startsWith("audio/") && mime !in setOf("application/octet-stream", "application/ogg")) {
                throw IOException("Kein Audio")
            }
            val limit = minOf(512L * 1024 * 1024, audioDir.usableSpace - 16_000_000)
            if (total > limit) throw IOException("Speicherplatz")
            var count = 0L
            var previous = 0
            stream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size == -1) break
                        count += size
                        if (count > limit) throw IOException("Datei zu groß")
                        out.write(buffer, 0, size)
                        val percent = if (total > 0) (100 * count / total).toInt() else 0
                        if (percent > previous) {
                            progress(percent)
                            previous = percent
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (count == 0L || (total > 0 && count != total)) {
                throw IOException("Unvollständig")
            }
            // A missing caption file must never break an otherwise valid download.
            if (ep.transcript.isNotBlank()) {
                try { cacheCaptions(ep) } catch (_: IOException) { /* Optional sidecar */ }
            }
            currentCoroutineContext().ensureActive()
            if (!part.renameTo(file(ep.id))) throw IOException("Speichern fehlgeschlagen")
        } finally {
            part.delete()
            if (!file(ep.id).isFile) captionsFile(ep.id).delete()
        }
    }
}
