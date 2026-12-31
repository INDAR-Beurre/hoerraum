package de.hoerraum

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

data class Show(val name: String, val feed: String, val page: String, val art: String = "")

data class Episode(
    val id: String,
    val title: String,
    val show: String,
    val audio: String,
    val art: String,
    val page: String,
    val date: Long,
    val duration: Long,
    val description: String,
    val transcript: String = "",
    val preview: Boolean = false,
    val notes: String = "",
)

/** Only suggest unheard full-length episodes from the selected show, in feed order. */
internal fun suggestedNext(current: Episode, feed: List<Episode>, done: (String) -> Boolean): List<Episode> {
    if (current.preview || !current.audio.startsWith("https://")) return emptyList()
    return feed.asSequence().filter {
        it.show == current.show && it.id != current.id && it.date <= current.date &&
            !it.preview && it.audio.startsWith("https://") && !done(it.id)
    }.distinctBy { it.id }.take(2).toList()
}

internal fun mergeFeeds(old: List<Episode>, fresh: List<Episode>, pinned: Set<String>): List<Episode> {
    if (fresh.isEmpty()) return old
    val updated = fresh.mapTo(hashSetOf()) { it.show }
    return (fresh + old.filter { it.show !in updated || it.id in pinned })
        .distinctBy { it.id }.sortedByDescending { it.date }
}

data class Caption(val start: Long, val end: Long, val text: String)

// Some feeds have outdated <link> values or point to Podigee. Keep the matching
// publisher page separate, so subscribers can always find the complete programme.
private fun station(name: String, subdomain: String, path: String, image: String) = Show(
    name,
    "https://$subdomain.podigee.io/feed/mp3",
    "https://www.faz.net/podcasts/$path/",
    "https://images.podigee-cdn.net/0x,$image",
)

val stations = listOf(
    station("Podcast für Deutschland", "podcastfuerdeutschland", "f-a-z-podcast-fuer-deutschland",
        "sGXgNVBzNcGiDgrUytHPEQXOkbEvfAPTdfXCtyIUJxL0=/https://main.podigee-cdn.net/uploads/u1465/851740cb-479f-4f43-87e4-581197b6d7a8.jpg"),
    station("Frühdenker", "fazfruehdenker", "f-a-z-podcast-fruehdenker",
        "sFNhjgLykMkH3k47C91qfomjBB4qpnm6vOzCQMaKb-po=/https://main.podigee-cdn.net/uploads/u1465/3f42d50f-4059-42ab-98c5-3eae72deea44.png"),
    station("Wissen", "fazwissen", "f-a-z-wissen-der-podcast",
        "sxH4Mkrk5KE1lCheaphdF3G7LosM7Yn6_guFGA3c0zkM=/https://main.podigee-cdn.net/uploads/u1465/cff330f8-26ff-4824-b0a0-3d9e377c9cc6.png"),
    station("Wirtschaftspodcast", "wirtschaftspodcast-faz", "wirtschaftspodcast",
        "sdff4C7aLrG_y9ltcVtCOHNn0tTIlXa7UBpXiETcPNxE=/https://main.podigee-cdn.net/uploads/u1465/0750d052-0828-493f-bfbe-d6dd880147ab.jpg"),
    station("Einspruch", "fazeinspruch", "f-a-z-einspruch-podcast",
        "s7P-4sbj0Vgek8fnxrIphjfqIDsDqj5g7HEy3vsD2O3o=/https://main.podigee-cdn.net/uploads/u1465/f7be6e82-69c6-4aa1-881a-3e2621f51e75.png"),
    station("Nico Lange", "nico-lange-faz", "nico-lange",
        "s9nw2bRw7pSvTbbgWQtakYDZhln5nHwRWvIRnRtW90v8=/https://main.podigee-cdn.net/uploads/u1465/eae0b85f-ecba-4d1c-a40f-5f120f63aa33.jpg"),
    station("Die VW-Story", "vw-serie", "vw-story",
        "syo8izlImOoXVxHqo6k-TIiXwqwSaOlkrTsbonSzca0g=/https://main.podigee-cdn.net/uploads/u1465/b999331f-f643-4f08-ad9f-6b3bfd9c1c30.jpg"),
    station("Digitalwirtschaft", "digitec", "f-a-z-digitalwirtschaft",
        "s9cqwVj8CvKAlSonLRLkTV1i-wPxXm2bWu1RPUTl9dsk=/https://main.podigee-cdn.net/uploads/u1465/1288abe8-60d6-431b-ad31-f35bde88e1a0.png"),
    station("Löhr & Pennekamp", "loehr-pennekamp", "loehr-pennekamp",
        "shjPpDN7uEfS--0s4KBpEikGM75Ya5nVagVc8tmG5rH0=/https://main.podigee-cdn.net/uploads/u1465/3e5e7c1b-562e-4f5c-8a9f-ba72de1daea2.jpg"),
    station("Machtprobe", "fazmachtprobe", "f-a-z-podcast-machtprobe",
        "s_dFlDGg5jV5kNXUyak2WFWltYsqIB5lVj4iHMHwON70=/https://main.podigee-cdn.net/uploads/u1465/48deff49-67fb-41ed-bad2-c252b52634c1.png"),
    station("Der Geschichtspodcast", "der-geschichtspodcast-faz-kas", "der-geschichtspodcast",
        "soXyy65o9RNbAd7S144RG7GWOnHwxEFJ_pLZmOm8Mzcg=/https://main.podigee-cdn.net/uploads/u1465/2ed4d651-9567-44d6-bb96-6ff84d02d3ae.png"),
    station("Richtig essen", "faz-richtig-essen", "richtig-essen",
        "smvj_nnhzGcFlwmPHb8XZ6aNbebfRZSSfWA_9P0muUU4=/https://main.podigee-cdn.net/uploads/u1465/7748b6e1-bd60-4b87-8541-9bd53ddeb1b4.png"),
    station("Künstliche Intelligenz", "kuenstlicheintelligenz", "f-a-z-digitalwirtschaft/f-a-z-kuenstliche-intelligenz-podcast",
        "swPVyBgQHPCQ1IPvWqSSDL_1lB02eKkIF-59hYFkMAP8=/https://main.podigee-cdn.net/uploads/u1465/79644fa9-6bf8-47c5-a070-e3a8057066da.png"),
    station("Bücher-Podcast", "fazbuecherpodcast", "f-a-z-buecher-podcast",
        "sek0k6dxvqKWJu0ymotYwoSqHpGjw2XD2Zf0dEoS1IDU=/https://main.podigee-cdn.net/uploads/u1465/816d33b9-8506-4e12-9ce1-9ce64b61f7ad.png"),
    station("Gesundheit", "fazgesundheit", "f-a-z-gesundheit-der-podcast",
        "sHABP66_mGCg4Ddc0a7fV8RuyLfP4ojrYdR6duJP7Xvk=/https://main.podigee-cdn.net/uploads/u1465/4be4c6c0-0c9c-4849-9227-29d67747c54d.png"),
    station("Wie erkläre ich’s meinem Kind?", "wie-erklaere-ich-es-meinem-kind", "wie-erklaere-ich-s-meinem-kind",
        "sUr4ZZ4U8jvlngQE0eYz68VG5uvU8mgqcaZjr1UfTr9U=/https://main.podigee-cdn.net/uploads/u1465/fc9052a4-8a1c-4a6d-bb03-7b4c13140214.png"),
    station("Bornschein", "fazbornschein", "f-a-z-digitalwirtschaft",
        "sq0U1uH5UapZfhbl0yCNt_PMWtaoTGlRrRUx71jjdDaY=/https://main.podigee-cdn.net/uploads/u1465/8ae48af0-441e-4810-ad67-7b6392f46ffa.png"),
)

/** Blocking calls. Use an IO dispatcher, never the main thread. */
fun readFeed(show: Show): List<Episode> = readPublisher(show.feed, "podigee.io") { parseFeed(show, it) }

internal fun readVtt(url: String) = readPublisher(url, "podigee-cdn.net") {
    it.bufferedReader(Charsets.UTF_8).readText()
}

fun readCaptions(url: String): List<Caption> = parseCaptions(readVtt(url))

/** Public show pages only. Callers must not attach a session or authentication header. */
internal fun readDirectory(url: String, domain: String) = readPublisher(url, domain) {
    it.bufferedReader(Charsets.UTF_8).readText()
}

internal fun readPublicHtml(url: String) = readPublisher(url, "faz.net") {
    listingHtml(it.reader(Charsets.UTF_8))
}

internal fun String.httpsOn(domain: String): String = runCatching {
    val parsed = URI(trim())
    val host = parsed.host?.lowercase() ?: return ""
    if (parsed.scheme.equals("https", true) && parsed.userInfo == null &&
        (parsed.port == -1 || parsed.port == 443) && (host == domain || host.endsWith(".$domain"))
    ) parsed.toASCIIString() else ""
}.getOrDefault("")

internal fun acceptsResponse(domain: String, contentType: String?): Boolean {
    val mime = contentType.orEmpty().substringBefore(';').trim().lowercase()
    return if (domain == "faz.net") mime == "text/html" || mime == "application/xhtml+xml"
    else mime != "text/html" && mime != "application/xhtml+xml"
}

private fun <T> readPublisher(url: String, domain: String, read: (InputStream) -> T): T {
    val address = url.httpsOn(domain)
    require(address.isNotEmpty())
    val connection = URI(address).toURL().openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept-Encoding", "gzip")
        connection.setRequestProperty("User-Agent", "Hoerraum/${BuildConfig.VERSION_NAME} (Android podcast reader)")
        if (connection.responseCode != 200 || !acceptsResponse(domain, connection.contentType)) {
            throw IOException("Unerwartete Antwort")
        }
        return connection.inputStream.use { input ->
            val decoded = if (connection.contentEncoding.equals("gzip", true)) GZIPInputStream(input, 16 * 1024) else input
            BoundedStream(decoded).use(read)
        }
    } finally {
        connection.disconnect()
    }
}

// Limit decompressed bytes, including in a malformed feed with no closing tags.
internal class BoundedStream(input: InputStream) : FilterInputStream(input) {
    private var remaining = 2 * 1024 * 1024
    override fun read(): Int {
        if (remaining <= 0) throw IOException("Response too large")
        return super.read().also { if (it >= 0) remaining-- }
    }
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0) throw IOException("Response too large")
        return super.read(bytes, offset, minOf(length, remaining)).also { if (it > 0) remaining -= it }
    }
}

private class PageComplete : SAXException()

private val saxFeatures = listOf(
    "http://apache.org/xml/features/disallow-doctype-decl" to true,
    "http://xml.org/sax/features/external-general-entities" to false,
    "http://xml.org/sax/features/external-parameter-entities" to false,
)

internal fun parseFeed(show: Show, input: InputStream): List<Episode> {
    return parsePodcast(show, input).episodes
}

internal fun parsePodcast(show: Show, input: InputStream, base: String = show.feed): PodcastFeed {
    val handler = FeedHandler(show, base)
    val factory = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        // Android's Expat and the JVM expose different subsets of SAX features.
        for ((feature, value) in saxFeatures) {
            try { setFeature(feature, value) } catch (_: Exception) { }
        }
    }
    try {
        factory.newSAXParser().parse(input, handler)
    } catch (_: PageComplete) {
        // Podigee is reverse chronological. Don't fetch the multi-megabyte archive.
    }
    val sorted = handler.episodes.sortedByDescending { it.date }
    if (!show.custom) return PodcastFeed(show, sorted)
    val name = show.name.ifBlank { handler.channelName }
    require(name.isNotBlank() && sorted.isNotEmpty())
    val channel = show.copy(name = name, art = handler.artwork)
    return PodcastFeed(channel, sorted.map { it.copy(show = name, art = it.art.ifEmpty { channel.art }) })
}

private class FeedHandler(val show: Show, base: String) : DefaultHandler() {
    val episodes = mutableListOf<Episode>()
    private val baseUrl = base.toHttpUrlOrNull()
    var artwork = show.art
    var channelName = ""
    private val path = mutableListOf<String>()
    private fun mediaUrl(value: String): String = if (value.isBlank()) "" else if (show.custom)
        rssUrl(baseUrl?.resolve(value)?.toString().orEmpty())
    else value.httpsOn("podigee-cdn.net")
    private var item: MutableMap<String, String>? = null
    private val buffer = StringBuilder()

    override fun resolveEntity(publicId: String?, systemId: String?): Nothing =
        throw SAXException("Unexpected external entity")

    override fun startElement(uri: String, localName: String, qName: String, attrs: Attributes) {
        buffer.setLength(0)
        if (path.size >= 64) throw SAXException("Zu tief verschachtelt")
        path.add(localName)
        if (show.custom && (path.first() != "rss" || (path.size >= 2 && path[1] != "channel"))) {
            throw SAXException("Kein RSS-Podcast")
        }
        when (localName) {
            "item" -> if (path.size == 3) item = mutableMapOf()
            "image" -> attrs.getValue("href")?.let(::mediaUrl)?.takeIf { it.isNotBlank() }?.let {
                if (item == null) artwork = it else item?.put("art", it)
            }
            "enclosure" -> {
                val mime = attrs.getValue("type").orEmpty().substringBefore(';').trim().lowercase()
                val url = mediaUrl(attrs.getValue("url").orEmpty())
                if (url.isNotEmpty() && (mime.startsWith("audio/") || (show.custom &&
                        mime in setOf("", "application/octet-stream", "application/ogg") &&
                        url.substringBefore('?').substringAfterLast('.').lowercase() in
                            setOf("mp3", "m4a", "ogg", "opus", "aac", "wav", "flac")))) {
                    item?.putIfAbsent("audio", url)
                }
            }
            "transcript" -> if (!show.custom && attrs.getValue("type") == "text/vtt") {
                item?.put("transcript", attrs.getValue("url").orEmpty().httpsOn("podigee-cdn.net"))
            }
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if ((item != null || show.custom) && buffer.length < 65_536)
            buffer.append(ch, start, minOf(length, 65_536 - buffer.length))
    }

    override fun endElement(uri: String, localName: String, qName: String) {
        path.removeAt(path.lastIndex)
        if (show.custom && item == null) {
            if (path.size == 2 && localName == "title" && channelName.isEmpty()) {
                channelName = plainText(buffer.toString()).filterNot(Char::isISOControl).take(150).trim()
            }
            if (path.size == 3 && path.last() == "image" && localName == "url" && artwork.isEmpty()) {
                artwork = mediaUrl(buffer.toString().trim())
            }
        }
        val fields = item ?: return
        if (path.size > 3) return
        when (localName) {
            "item" -> {
                item = null
                val episode = buildEpisode(fields) ?: return
                if (episodes.none { it.id == episode.id }) episodes.add(episode)
                if (episodes.size >= 30) throw PageComplete()
            }
            "encoded" -> if (uri == "http://purl.org/rss/1.0/modules/content/" && path.size == 3)
                buffer.toString().trim().takeIf { it.isNotEmpty() }?.let { fields["notes"] = it }
            "title", "description", "summary", "link", "guid", "pubDate", "duration", "episodeType" -> {
                val value = buffer.toString().trim()
                if (value.isNotEmpty()) fields.putIfAbsent(localName, value)
            }
        }
    }

    private fun buildEpisode(fields: Map<String, String>): Episode? {
        val title = plainText(fields["title"] ?: return null)
        if (title.isBlank()) return null
        val audio = fields["audio"].orEmpty()
        if (show.custom && audio.isBlank()) return null
        val key = fields["guid"] ?: if (show.custom) audio else fields["link"] ?: audio.ifEmpty { title }
        val url = if (show.custom) "" else fields["link"].orEmpty().httpsOn("faz.net").ifEmpty { show.page.httpsOn("faz.net") }
        val date = runCatching {
            ZonedDateTime.parse(fields["pubDate"].orEmpty(), DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()
        }.getOrDefault(0L)
        val summary = fields["description"] ?: fields["summary"].orEmpty()
        val notes = fields["notes"] ?: summary
        return Episode(
            id = UUID.nameUUIDFromBytes("${show.feed}\n$key".toByteArray()).toString(),
            title = title,
            show = show.name,
            audio = audio,
            art = fields["art"] ?: artwork,
            page = url,
            date = date,
            duration = milliseconds(fields["duration"].orEmpty()) ?: 0L,
            description = plainText(summary.ifBlank { notes }),
            notes = notes,
            transcript = fields["transcript"].orEmpty(),
            preview = fields["episodeType"] == "trailer" || previewLabel.containsMatchIn(title),
        )
    }
}

// A short morning bulletin and a promotional mention of FAZ+ are both
// common in full episodes. Only classify an explicit trailer or audio sample.
private val previewLabel = Regex("""(?i)^(?:\[|\()?(?:trailer|teaser|hörprobe|vorschau)\b""")
private val markup = Regex("<[^>]+>")
private val whitespace = Regex("\\s+")
private fun plainText(value: String): String = value.replace(markup, " ")
    .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    .replace(whitespace, " ").trim()

private fun milliseconds(value: String): Long? {
    val parts = value.split(':')
    if (parts.size !in 1..3) return null
    var seconds = 0.0
    for (part in parts) {
        val number = part.replace(',', '.').toDoubleOrNull() ?: return null
        if (!number.isFinite() || number < 0) return null
        seconds = seconds * 60 + number
    }
    return (seconds * 1000).plus(0.5).toLong().takeIf { it <= 7L * 24 * 3600 * 1000 }
}

private val cueTime = Regex("""^([\d:.,]+)\s+-->\s+([\d:.,]+)(?:\s.*)?$""")
internal fun parseCaptions(vtt: String): List<Caption> = buildList {
    val lines = vtt.lineSequence().iterator()
    while (lines.hasNext()) {
        val match = cueTime.matchEntire(lines.next().trim()) ?: continue
        val start = milliseconds(match.groupValues[1]) ?: continue
        val end = milliseconds(match.groupValues[2]) ?: continue
        val body = StringBuilder()
        while (lines.hasNext()) {
            val line = lines.next().trim()
            if (line.isEmpty()) break
            body.append(line).append(' ')
        }
        val text = plainText(body.toString())
        if (text.isNotEmpty() && end > start) add(Caption(start, end, text))
    }
}.sortedBy { it.start }
