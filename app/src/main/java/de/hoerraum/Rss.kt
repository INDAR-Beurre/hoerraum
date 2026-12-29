package de.hoerraum

import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** RSS subscriptions never enter the FAZ directory or its signed-in browser. */
internal val Show.custom get() = page.isEmpty() && feed.isNotEmpty()
internal data class PodcastFeed(val show: Show, val episodes: List<Episode>)

internal fun rssUrl(raw: String): String {
    if (raw.length > 8192 || raw.any { it.isISOControl() || it == '\\' }) return ""
    val url = raw.trim().toHttpUrlOrNull() ?: return ""
    if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return ""
    val host = url.host.trimEnd('.')
    if ('.' !in host || host.substringAfterLast('.').none(Char::isLetter) ||
        ':' in host || host.endsWith(".local") || host.endsWith(".localhost")) return ""
    return url.newBuilder().fragment(null).build().toString()
}

internal fun isPublicAddress(ip: InetAddress): Boolean {
    if (ip.isAnyLocalAddress || ip.isSiteLocalAddress || ip.isLinkLocalAddress ||
        ip.isLoopbackAddress || ip.isMulticastAddress) return false
    val a = ip.address[0].toInt() and 255
    val b = ip.address[1].toInt() and 255
    if (ip is Inet4Address) return a in 1..223 && !(a == 100 && b in 64..127) &&
        !(a == 198 && b in 18..19)
    return a in 0x20..0x3f
}

// Validate the addresses used by the actual socket on every hop, including CDN redirects.
// No WebView cookie store, authorization headers or cross-protocol redirects.
internal val podcastClient by lazy {
    OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname).filter(::isPublicAddress).ifEmpty { throw UnknownHostException() }
        })
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            if (rssUrl(request.url.toString()).isEmpty()) throw IOException("Ungültige Adresse")
            // Keep HTTPS podcast/CDN redirects, validating Location before the next connection.
            val response = chain.proceed(request)
            val location = response.header("Location")
            if (response.isRedirect && location != null &&
                rssUrl(request.url.resolve(location)?.toString().orEmpty()).isEmpty()) {
                response.close()
                throw IOException("Ungültige Weiterleitung")
            }
            response
        }
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
}

private val feedClient by lazy { podcastClient.newBuilder().callTimeout(30, TimeUnit.SECONDS).build() }

internal fun podcastRequest(url: String) = Request.Builder().url(rssUrl(url))
    .header("User-Agent", "Hoerraum/${BuildConfig.VERSION_NAME} Android").build()

internal fun readRss(show: Show): PodcastFeed {
    require(show.custom)
    return feedClient.newCall(podcastRequest(show.feed)).execute().use { response ->
        val body = response.body ?: throw IOException()
        if (response.code != 200 || !acceptsResponse("rss", body.contentType()?.toString())) throw IOException()
        BoundedStream(body.byteStream()).use { parsePodcast(show, it, response.request.url.toString()) }
    }
}

internal fun uniqueShowName(title: String, existing: Collection<String>): String {
    val names = existing.mapTo(hashSetOf()) { it.lowercase() }
    names += listOf("*", OWN_RECORDINGS.lowercase())
    if (title.lowercase() !in names) return title
    return generateSequence(1) { it + 1 }.map { "$title · RSS" + if (it == 1) "" else " $it" }
        .first { it.lowercase() !in names }
}
