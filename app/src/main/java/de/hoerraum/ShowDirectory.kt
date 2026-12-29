package de.hoerraum

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

// This query is fixed. No search terms, library contents or WebView state leave the device.
private const val DIRECTORY =
    "https://itunes.apple.com/search?term=frankfurter+allgemeine+zeitung&country=de&entity=podcast&limit=100"

private val feedUrl = Regex("""https://[a-z0-9][a-z0-9-]{0,62}\.podigee\.io/feed/mp3""")
private val showUrl = Regex("""https://www\.faz\.net/podcasts/(?:[a-z0-9-]+/){1,3}""")
private val cover = Regex("""https://is[0-9]+-ssl\.mzstatic\.com/image/[a-zA-Z0-9_./-]+""")
private val navigation = Regex("""<a\b([^>]{1,2048})>(.{0,512}?)</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val link = Regex("""\bhref=["']([^"']+)["']""")
private val label = Regex("""\btitle=["']([^"']+)["']""")
private val prefix = Regex("""(?i)^F\.?A\.?Z\.?\s+""")

private fun title(value: String) = value.trim().replace(prefix, "").trim()
    .takeIf { it.length in 2..150 && it != OWN_RECORDINGS && it.none(Char::isISOControl) }

internal fun directoryFeed(artist: String, artistId: Long, name: String, feed: String, art: String): Show? {
    if (artist != "Frankfurter Allgemeine Zeitung" && artist != "Frankfurter Allgemeine Zeitung FAZ") return null
    if (artistId != 0L && artistId != 1402216906L) return null
    if (!feedUrl.matches(feed)) return null
    return Show(title(name) ?: return null, feed, FAZ_PODCASTS, art.takeIf(cover::matches).orEmpty())
}

internal fun readDirectoryFeeds(): List<Show> {
    val items = JSONObject(readDirectory(DIRECTORY, "itunes.apple.com")).getJSONArray("results")
    return (0 until minOf(100, items.length())).mapNotNull { i ->
        val item = items.optJSONObject(i) ?: return@mapNotNull null
        if (item.optString("kind") != "podcast") return@mapNotNull null
        directoryFeed(item.optString("artistName"), item.optLong("artistId", 0), item.optString("collectionName"),
            item.optString("feedUrl"), item.optString("artworkUrl600"))
    }.also { require(it.isNotEmpty()) }
}

internal fun directoryPages(html: String): List<Show> =
    navigation.findAll(html.substringBefore("</main>")).mapNotNull { match ->
        val attributes = match.groupValues[1]
        if ("department-nav-item" !in attributes) return@mapNotNull null
        val href = link.find(attributes)?.groupValues?.get(1) ?: return@mapNotNull null
        val url = runCatching { URI(FAZ_PODCASTS).resolve(href).toString() }.getOrNull() ?: return@mapNotNull null
        if (!showUrl.matches(url)) return@mapNotNull null
        val name = htmlText(label.find(attributes)?.groupValues?.get(1) ?: match.groupValues[2])
        Show(title(name) ?: return@mapNotNull null, "", url)
    }.distinctBy { it.page }.take(60).toList()

internal fun readDirectoryPages() = directoryPages(readDirectory(FAZ_PODCASTS, "faz.net"))
    .also { require(it.isNotEmpty()) }

private fun nameKey(name: String) = name.substringBefore(" – ").substringBefore(" - ")
    .lowercase().filter(Char::isLetterOrDigit)

// A listing can arrive before its RSS feed or vice versa. Keep the existing display name
// for follows and cached episodes, and never replace an established feed using a title.
internal fun mergeShows(existing: List<Show>, candidates: List<Show>): List<Show> {
    val shows = existing.toMutableList()
    for (candidate in candidates) {
        if (candidate.feed.isNotEmpty() && shows.any { it.feed == candidate.feed }) continue
        if (candidate.page != FAZ_PODCASTS && shows.any { it.page == candidate.page }) continue
        val index = shows.indexOfFirst { nameKey(it.name) == nameKey(candidate.name) }
        if (index >= 0) {
            val old = shows[index]
            shows[index] = old.copy(feed = old.feed.ifEmpty { candidate.feed },
                page = if (old.page == FAZ_PODCASTS) candidate.page else old.page,
                art = old.art.ifEmpty { candidate.art })
        } else if (shows.size < 160) shows.add(candidate)
    }
    return shows
}

internal fun encodeShows(shows: List<Show>): String = JSONArray(shows.drop(stations.size).map {
    JSONObject().put("name", it.name).put("feed", it.feed).put("page", it.page).put("art", it.art)
}).toString()

internal fun restoreShows(value: String?): List<Show> = runCatching {
    val data = JSONArray(value ?: "[]")
    mergeShows(stations, (0 until minOf(160, data.length())).mapNotNull { i ->
        val obj = data.getJSONObject(i)
        val feed = obj.getString("feed")
        val page = obj.getString("page")
        if (feed.isNotEmpty() && !feedUrl.matches(feed)) return@mapNotNull null
        if (!showUrl.matches(page) && (page != FAZ_PODCASTS || feed.isEmpty())) return@mapNotNull null
        Show(title(obj.getString("name")) ?: return@mapNotNull null, feed, page,
            obj.optString("art").takeIf(cover::matches).orEmpty())
    })
}.getOrDefault(stations)

// User subscriptions have their own store. Never treat feed-supplied links as publisher pages.
internal fun encodeSubscriptions(shows: List<Show>) = JSONArray(shows.map {
    JSONObject().put("name", it.name).put("feed", it.feed).put("art", it.art)
}).toString()

internal fun restoreSubscriptions(value: String?, directory: List<Show>): List<Show> {
    val data = runCatching { JSONArray(value ?: "[]") }.getOrNull() ?: return emptyList()
    val urls = directory.mapTo(hashSetOf()) { it.feed }
    val names = directory.mapTo(hashSetOf()) { it.name }
    return buildList {
        for (i in 0 until data.length()) {
            val row = data.optJSONObject(i) ?: continue
            val url = rssUrl(row.optString("feed"))
            val name = row.optString("name")
            if (name.isBlank() || name == "*" || name == OWN_RECORDINGS || name.any(Char::isISOControl)) continue
            if (url.isNotEmpty() && urls.add(url) && names.add(name)) {
                add(Show(name, url, "", rssUrl(row.optString("art"))))
            }
        }
    }
}
