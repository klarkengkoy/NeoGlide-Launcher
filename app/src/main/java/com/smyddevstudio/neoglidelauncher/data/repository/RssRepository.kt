package com.smyddevstudio.neoglidelauncher.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class RssFeedSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false
)

data class RssArticle(
    val title: String,
    val link: String,
    val sourceName: String,
    val publishedMillis: Long,
    val summary: String = "",
    val imageUrl: String? = null
)

/**
 * Lightweight, zero-dependency RSS 2.0 & Atom parser using Android's built-in XmlPullParser.
 * Lazy-loaded only when the user swipes to the News Feed panel, with a 15-minute memory cache.
 */
@Singleton
class RssRepository @Inject constructor(
    private val json: Json
) {
    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val TIMEOUT_MS = 10_000
        private const val MAX_ARTICLES_PER_FEED = 15

        val DEFAULT_FEEDS = listOf(
            RssFeedSource(
                id = "android_dev",
                name = "Android Developers",
                url = "https://android-developers.googleblog.com/feeds/posts/default?alt=rss"
            ),
            RssFeedSource(
                id = "ars_technica",
                name = "Ars Technica",
                url = "https://feeds.arstechnica.com/arstechnica/index"
            ),
            RssFeedSource(
                id = "the_verge",
                name = "The Verge",
                url = "https://www.theverge.com/rss/index.xml"
            ),
            RssFeedSource(
                id = "hacker_news",
                name = "Hacker News",
                url = "https://hnrss.org/frontpage"
            ),
            RssFeedSource(
                id = "bbc_world",
                name = "BBC World",
                url = "https://feeds.bbci.co.uk/news/world/rss.xml"
            )
        )
    }

    private var cachedArticles: List<RssArticle> = emptyList()
    private var lastFetchMillis: Long = 0L
    private var lastFeedSignature: String = ""

    fun decodeFeeds(rawJson: String?): List<RssFeedSource> {
        if (rawJson.isNullOrBlank()) return DEFAULT_FEEDS
        return try {
            val decoded = json.decodeFromString<List<RssFeedSource>>(rawJson)
            if (decoded.isEmpty()) DEFAULT_FEEDS else decoded
        } catch (_: Exception) {
            DEFAULT_FEEDS
        }
    }

    fun encodeFeeds(feeds: List<RssFeedSource>): String {
        return json.encodeToString(feeds)
    }

    suspend fun fetchArticles(
        sources: List<RssFeedSource>,
        forceRefresh: Boolean = false
    ): List<RssArticle> = withContext(Dispatchers.IO) {
        val enabled = sources.filter { it.enabled }
        if (enabled.isEmpty()) {
            cachedArticles = emptyList()
            lastFetchMillis = System.currentTimeMillis()
            lastFeedSignature = ""
            return@withContext emptyList()
        }

        val signature = enabled.joinToString("|") { "${it.id}:${it.url}" }
        val now = System.currentTimeMillis()
        if (!forceRefresh &&
            signature == lastFeedSignature &&
            cachedArticles.isNotEmpty() &&
            (now - lastFetchMillis) < CACHE_TTL_MS
        ) {
            return@withContext cachedArticles
        }

        val articles = coroutineScope {
            enabled.map { source ->
                async { fetchSingleFeed(source) }
            }.awaitAll()
        }
            .flatten()
            .distinctBy { it.link.ifBlank { it.title } }
            .sortedByDescending { it.publishedMillis }
            .take(80)

        if (articles.isNotEmpty()) {
            cachedArticles = articles
            lastFetchMillis = now
            lastFeedSignature = signature
        }
        articles.ifEmpty { cachedArticles }
    }

    private fun fetchSingleFeed(source: RssFeedSource): List<RssArticle> {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "NeoGlideLauncher/2.0 (Android RSS Reader)")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
            }
            if (connection.responseCode !in 200..299) {
                return emptyList()
            }
            connection.inputStream.use { stream ->
                parseXmlFeed(stream, source.name)
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseXmlFeed(input: InputStream, sourceName: String): List<RssArticle> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(input, null)

        val articles = mutableListOf<RssArticle>()
        var eventType = parser.eventType
        var insideItem = false
        var currentTag = ""

        var title = ""
        var link = ""
        var summary = ""
        var rawHtmlForImage = ""
        var imageUrl = ""
        var imageWidth = -1
        var pubDate = ""

        while (eventType != XmlPullParser.END_DOCUMENT && articles.size < MAX_ARTICLES_PER_FEED) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tagName = parser.name.lowercase(Locale.US)
                    currentTag = tagName
                    if (tagName == "item" || tagName == "entry") {
                        insideItem = true
                        title = ""
                        link = ""
                        summary = ""
                        rawHtmlForImage = ""
                        imageUrl = ""
                        imageWidth = -1
                        pubDate = ""
                    } else if (insideItem && tagName == "link") {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank() && link.isBlank()) {
                            link = href.trim()
                        }
                    } else if (insideItem && (tagName == "media:content" || tagName == "media:thumbnail")) {
                        val url = parser.getAttributeValue(null, "url")?.trim()?.replace("&amp;", "&").orEmpty()
                        val rawWidth = parser.getAttributeValue(null, "width")?.toIntOrNull()
                        val width = rawWidth ?: 0
                        val medium = parser.getAttributeValue(null, "medium")?.lowercase(Locale.US).orEmpty()
                        val type = parser.getAttributeValue(null, "type")?.lowercase(Locale.US).orEmpty()
                        val isImage = medium.isBlank() || medium == "image" || type.startsWith("image/")
                        val isTrackingPixel = (rawWidth != null && rawWidth <= 2) ||
                            url.contains("feedburner.com/~", ignoreCase = true) ||
                            url.contains("/pixel", ignoreCase = true)
                        if (isImage && !isTrackingPixel && isHttpUrl(url) && (imageUrl.isBlank() || width > imageWidth)) {
                            imageUrl = url
                            imageWidth = width
                        }
                    } else if (insideItem && tagName == "enclosure") {
                        if (imageUrl.isBlank()) {
                            val url = parser.getAttributeValue(null, "url")?.trim()?.replace("&amp;", "&").orEmpty()
                            val type = parser.getAttributeValue(null, "type")?.lowercase(Locale.US).orEmpty()
                            if (isHttpUrl(url) && (type.startsWith("image/") || hasImageExtension(url))) {
                                imageUrl = url
                            }
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text.orEmpty()
                        when (currentTag) {
                            "title" -> title += text
                            "link" -> if (link.isBlank()) link += text
                            "description", "summary", "content", "content:encoded" -> {
                                if (summary.length < 300) summary += text
                                if (imageUrl.isBlank() && rawHtmlForImage.length < 4000) {
                                    rawHtmlForImage += text
                                }
                            }
                            "pubdate", "published", "updated", "dc:date" -> {
                                if (pubDate.isBlank()) pubDate += text
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tagName = parser.name.lowercase(Locale.US)
                    if (insideItem && (tagName == "item" || tagName == "entry")) {
                        val cleanTitle = cleanHtml(title).trim()
                        val cleanLink = link.trim()
                        val resolvedImage = imageUrl.ifBlank { extractFirstImageUrl(rawHtmlForImage) }
                        if (cleanTitle.isNotEmpty() && isHttpUrl(cleanLink)) {
                            articles.add(
                                RssArticle(
                                    title = cleanTitle,
                                    link = cleanLink,
                                    sourceName = sourceName,
                                    publishedMillis = parseDate(pubDate.trim()),
                                    summary = cleanHtml(summary).trim().take(160),
                                    imageUrl = resolvedImage.ifBlank { null }
                                )
                            )
                        }
                        insideItem = false
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        return articles
    }

    private fun isHttpUrl(url: String): Boolean {
        return url.startsWith("https://") || url.startsWith("http://")
    }

    private fun hasImageExtension(url: String): Boolean {
        val clean = url.substringBefore('?').lowercase(Locale.US)
        return clean.endsWith(".jpg") || clean.endsWith(".jpeg") ||
            clean.endsWith(".png") || clean.endsWith(".webp") || clean.endsWith(".gif")
    }

    private fun extractFirstImageUrl(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        val regex = Regex("""<img[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        return regex.find(rawHtml)?.groupValues?.getOrNull(1)?.trim()?.replace("&amp;", "&").orEmpty()
    }

    private fun cleanHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
    }

    private fun parseDate(dateStr: String): Long {
        if (dateStr.isBlank()) return 0L
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(dateStr)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
