package de.hoerraum

import java.net.URI
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.Reader

/** A public FAZ+ episode link. Playback and entitlement remain on the publisher's page. */
data class PublisherEpisode(
    val id: String,
    val title: String,
    val show: String,
    val page: String,
    val art: String = "",
)

internal const val CATALOG_TTL = 15 * 60_000L
/** How often an open page looks again. A little longer, or the last answer would still count as fresh. */
internal const val CATALOG_CHECK = CATALOG_TTL + 60_000L
internal fun isFresh(timestamp: Long, now: Long) =
    timestamp > 0 && now - timestamp in 0L until CATALOG_TTL

// Only public, canonical catalogue metadata belongs here. The WebView never writes this file.
internal data class Listing(val fetched: Long, val episodes: List<PublisherEpisode>)

internal fun writeListing(out: DataOutputStream, show: Show, data: Listing) {
    out.writeUTF(show.page)
    out.writeLong(data.fetched)
    out.writeInt(data.episodes.size)
    data.episodes.forEach {
        out.writeUTF(it.page)
        out.writeUTF(it.title)
    }
}

internal fun readListing(input: DataInputStream, show: Show): Listing {
    require(input.readUTF() == show.page)
    val fetched = input.readLong()
    val count = input.readInt()
    require(count in 0..40)
    return Listing(fetched, List(count) {
        val page = input.readUTF()
        require(publisherLink(page) == page)
        val title = input.readUTF()
        require(title.isNotBlank())
        PublisherEpisode(page, title, show.name, page, show.art)
    })
}

// Skip the page header and stop before the publisher's large serialized application state.
// Keep marker overlap between reads. No HTML is persisted.
internal fun listingHtml(reader: Reader): String {
    val buf = CharArray(8192)
    val body = StringBuilder()
    var started = false
    while (true) {
        val n = reader.read(buf)
        if (n < 0) break
        val from = (body.length - 7).coerceAtLeast(0)
        body.append(buf, 0, n)
        if (!started) {
            val first = body.indexOf("<article")
            if (first < 0) {
                body.delete(0, (body.length - 7).coerceAtLeast(0))
                continue
            }
            body.delete(0, first)
            started = true
        }
        val end = body.indexOf("</main>", from)
        if (end >= 0) return body.substring(0, end)
    }
    return if (started) body.toString() else ""
}

private val articleBreak = Regex("""(?i)</article\s*>""")
private val plusBadge = Regex("""multi-color-icon-fplus""")
private val podcastBadge = Regex("""teaser-podcast-label""")
private val titleTag = Regex(
    """data-selector=["']teaser-object-title["'][^>]*>(.*?)</div>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val hrefTag = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val spaces = Regex("""\s+""")
private val htmlTag = Regex("""<[^>]*>""")
private val numericEntity = Regex("""&#(?:x([0-9a-f]+)|([0-9]+));""", RegexOption.IGNORE_CASE)

private fun decodeEntities(value: String): String {
    val decoded = numericEntity.replace(value) { match ->
        val code = match.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull(16)
            ?: match.groupValues[2].toIntOrNull()
        code?.takeIf { it in 1..0x10ffff }?.let { String(Character.toChars(it)) } ?: ""
    }
    return decoded.replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
}

internal fun htmlText(value: String): String = decodeEntities(htmlTag.replace(value, " "))
    .replace(spaces, " ").trim()

/** Keep only episode titles and canonical FAZ.NET links from the public show page. */
fun parsePublisherEpisodes(show: Show, html: String): List<PublisherEpisode> {
    val start = html.indexOf("<article")
    if (start < 0) return emptyList()
    val base = URI(show.page)
    return articleBreak.splitToSequence(html.substring(start)).mapNotNull article@{ article ->
        if (!plusBadge.containsMatchIn(article) || !podcastBadge.containsMatchIn(article)) return@article null
        val title = titleTag.find(article)?.groupValues?.get(1)?.let(::htmlText).orEmpty()
        if (title.isBlank()) return@article null
        val link = hrefTag.findAll(article).mapNotNull link@{ match ->
            val raw = decodeEntities(match.groupValues[1]).replace("&amp;", "&")
            val absolute = runCatching { base.resolve(raw).toString() }.getOrNull() ?: return@link null
            publisherLink(absolute)
        }.firstOrNull() ?: return@article null
        PublisherEpisode(link, title, show.name, link, show.art)
    }.distinctBy { it.page }.take(40).toList()
}

/** Public catalogue fetch only. No cookies, authorization header or account page is involved. */
fun readPublisherEpisodes(show: Show): List<PublisherEpisode> =
    parsePublisherEpisodes(show, readPublicHtml(show.page))
