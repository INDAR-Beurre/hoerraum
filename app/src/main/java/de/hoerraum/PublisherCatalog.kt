package de.hoerraum

import java.net.URI

/** A public FAZ+ episode link. Playback and entitlement remain on the publisher's page. */
data class PublisherEpisode(
    val id: String,
    val title: String,
    val show: String,
    val page: String,
)

val PublisherEpisode.art get() = stations.firstOrNull { it.name == show }?.art.orEmpty()

private val articleBreak = Regex("""(?i)</article\s*>""")
private val plusBadge = Regex("""multi-color-icon-fplus""")
private val podcastBadge = Regex("""teaser-podcast-label""")
private val titleTag = Regex(
    """data-selector=["']teaser-object-title["'][^>]*>(.*?)</div>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val hrefTag = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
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

private fun htmlText(value: String): String = decodeEntities(htmlTag.replace(value, " "))
    .replace(Regex("""\s+"""), " ").trim()

/** Keep only episode titles and canonical FAZ.NET links from the public show page. */
fun parsePublisherEpisodes(show: Show, html: String): List<PublisherEpisode> {
    val articles = html.substringAfter("<article", "").let { first ->
        if (first.isEmpty()) emptyList() else ("<article" + first).split(articleBreak)
    }
    return articles.asSequence().mapNotNull { article ->
        if (!plusBadge.containsMatchIn(article) || !podcastBadge.containsMatchIn(article)) return@mapNotNull null
        val title = titleTag.find(article)?.groupValues?.get(1)?.let(::htmlText).orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val link = hrefTag.findAll(article).mapNotNull { match ->
            val raw = decodeEntities(match.groupValues[1]).replace("&amp;", "&")
            val absolute = runCatching { URI(show.page).resolve(raw).toString() }.getOrNull() ?: return@mapNotNull null
            publisherLink(absolute)
        }.firstOrNull() ?: return@mapNotNull null
        PublisherEpisode(link, title, show.name, link)
    }.distinctBy { it.page }.take(40).toList()
}

/** Public catalogue fetch only. No cookies, authorization header or account page is involved. */
fun readPublisherEpisodes(show: Show): List<PublisherEpisode> =
    parsePublisherEpisodes(show, readPublicHtml(show.page))
