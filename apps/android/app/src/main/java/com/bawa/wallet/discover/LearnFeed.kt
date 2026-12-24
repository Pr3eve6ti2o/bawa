// Learn live (15 Dec 2026): keyless RSS from allowlisted
// reputable sources, headline+summary+link only. Data layer
// drafted by an external model via Experiential (Bawa's
// direction), reviewed line-by-line by Muse before landing:
// XXE-hardened SAX, https+allowlist link gate, per-feed
// failure isolation, 15-min TTL, in-flight dedupe.
package com.bawa.wallet.discover

import java.io.StringReader
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

data class LiveArticle(
    val id: String,
    val title: String,
    val summary: String,
    val source: String,
    val host: String,
    val url: String,
    val imageUrl: String?,
    val publishedAtMillis: Long,
    val category: String
)

object LearnSources {

    data class Source(
        val name: String,
        val feedUrl: String,
        val allowedHosts: Set<String>,
        val category: String,
        val imageHosts: Set<String> = emptySet()
    ) {
        fun allowsHost(host: String): Boolean =
            allowedHosts.any { matchesHost(host, it) }

        fun allowsImageHost(host: String): Boolean =
            allowsHost(host) || imageHosts.any { matchesHost(host, it) }

        private fun matchesHost(host: String, domain: String): Boolean {
            val normalized = host.lowercase(Locale.ROOT)
            return normalized == domain || normalized.endsWith(".$domain")
        }
    }

    val coinDesk = Source(
        name = "CoinDesk",
        feedUrl = "https://www.coindesk.com/arc/outboundfeeds/rss/",
        allowedHosts = setOf("coindesk.com"),
        category = "Markets",
        imageHosts = setOf("cdn.sanity.io")
    )

    val cointelegraph = Source(
        name = "Cointelegraph",
        feedUrl = "https://cointelegraph.com/rss",
        allowedHosts = setOf("cointelegraph.com"),
        category = "News"
    )

    val decrypt = Source(
        name = "Decrypt",
        feedUrl = "https://decrypt.co/feed",
        allowedHosts = setOf("decrypt.co"),
        category = "Web3"
    )

    val theBlock = Source(
        name = "The Block",
        feedUrl = "https://www.theblock.co/rss.xml",
        allowedHosts = setOf("theblock.co"),
        category = "Markets",
        imageHosts = setOf("tbstat.com")
    )

    val bitcoinMagazine = Source(
        name = "Bitcoin Magazine",
        // Batch 10 live check: /.rss/full/ 301-redirects
        // to http://bitcoinmagazine.com/feed — an https
        // downgrade the fetcher followed. /feed answers
        // 200 over https as RSS; carry the canonical URL.
        feedUrl = "https://bitcoinmagazine.com/feed",
        allowedHosts = setOf("bitcoinmagazine.com"),
        category = "Bitcoin"
    )

    val ethereumFoundation = Source(
        name = "Ethereum Foundation",
        feedUrl = "https://blog.ethereum.org/feed.xml",
        allowedHosts = setOf("ethereum.org"),
        category = "Ethereum"
    )

    // Mega (19 Dec 2026): five more keyless sources, each
    // live-verified from the VM with the house UA (200 +
    // item count + image hosts in
    // connect3h/findings/cross-swap-learn.md). Canonical
    // feed URLs are carried where the short form redirects
    // (Blockworks .co -> .com, Bankless /feed -> /rss/feed,
    // Defiant /feed -> /api/feed) so no fetch depends on a
    // redirect staying https. The Block answered 403 from
    // the VM the same day — breadth here is resilience: one
    // dead/blocked feed never empties Learn.
    val theDefiant = Source(
        name = "The Defiant",
        feedUrl = "https://thedefiant.io/api/feed",
        allowedHosts = setOf("thedefiant.io"),
        category = "DeFi",
        imageHosts = setOf("cdn.sanity.io")
    )

    val blockworks = Source(
        name = "Blockworks",
        feedUrl = "https://blockworks.com/feed",
        allowedHosts = setOf("blockworks.com"),
        category = "Markets"
    )

    val dlNews = Source(
        name = "DL News",
        feedUrl = "https://www.dlnews.com/arc/outboundfeeds/rss/",
        allowedHosts = setOf("dlnews.com"),
        category = "News",
        imageHosts = setOf(
            "dl-production-assets.s3.eu-central-1.amazonaws.com",
            "dl-migration-assets.s3.eu-central-1.amazonaws.com",
            "dl-assets-backup.s3.eu-central-1.amazonaws.com",
        )
    )

    val bankless = Source(
        name = "Bankless",
        feedUrl = "https://www.bankless.com/rss/feed",
        allowedHosts = setOf("bankless.com"),
        category = "DeFi",
        imageHosts = setOf("cdn.bankless.com")
    )

    val bitcoinCore = Source(
        name = "Bitcoin Core",
        feedUrl = "https://bitcoincore.org/en/rss.xml",
        allowedHosts = setOf("bitcoincore.org"),
        category = "Bitcoin"
    )

    val all: List<Source> = listOf(
        coinDesk,
        cointelegraph,
        decrypt,
        theBlock,
        bitcoinMagazine,
        ethereumFoundation,
        theDefiant,
        blockworks,
        dlNews,
        bankless,
        bitcoinCore
    )

    /**
     * Reuse this check before opening an article, including redirected URLs.
     * A valid feed entry must never grant unrestricted browser navigation.
     */
    fun isAllowedArticleUrl(url: String): Boolean {
        val uri = secureUri(url) ?: return false
        return all.any { it.allowsHost(uri.host) }
    }

    internal fun articleUri(url: String, source: Source): URI? =
        secureUri(url)?.takeIf { source.allowsHost(it.host) }

    internal fun imageUri(url: String, source: Source): URI? =
        secureUri(url)?.takeIf { source.allowsImageHost(it.host) }

    private fun secureUri(value: String): URI? {
        if (value.isBlank() || value.length > MAX_URL_LENGTH) return null

        val uri = try {
            URI(value.trim())
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: java.net.URISyntaxException) {
            return null
        }

        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.isOpaque || uri.host.isNullOrBlank()) return null
        if (uri.rawUserInfo != null) return null
        if (uri.port != -1 && uri.port != 443) return null

        return uri
    }

    private const val MAX_URL_LENGTH = 4096
}

object RssParser {

    private const val MAX_XML_LENGTH = 6_000_000
    private const val MAX_ITEMS = 500
    private const val MAX_DEPTH = 64
    private const val MAX_FIELD_LENGTH = 24_000
    private const val MAX_TITLE_LENGTH = 240
    // Spec 23 Dec News reels: ~60-second quick read needs a
    // bit-detailed summary (was 220 chars, one breath).
    private const val MAX_SUMMARY_LENGTH = 900

    private val forbiddenDeclarations = Regex(
        """<!\s*(?:DOCTYPE|ENTITY)\b""",
        RegexOption.IGNORE_CASE
    )

    private val whitespace = Regex("""[\s\u00A0]+""")

    private val htmlTags = Regex("""<[^>]*>""")

    private val unsafeText = Regex(
        """[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\u202A-\u202E\u2066-\u2069]"""
    )

    private val htmlEntities = Regex(
        """&(#(?:[xX][0-9a-fA-F]{1,8}|[0-9]{1,10})|[a-zA-Z][a-zA-Z0-9]{1,31});"""
    )

    private val namedEntities = mapOf(
        "amp" to "&",
        "AMP" to "&",
        "lt" to "<",
        "LT" to "<",
        "gt" to ">",
        "GT" to ">",
        "quot" to "\"",
        "QUOT" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ensp" to " ",
        "emsp" to " ",
        "thinsp" to " ",
        "ndash" to "–",
        "mdash" to "—",
        "lsquo" to "‘",
        "rsquo" to "’",
        "sbquo" to "‚",
        "ldquo" to "“",
        "rdquo" to "”",
        "bdquo" to "„",
        "hellip" to "…",
        "bull" to "•",
        "middot" to "·",
        "laquo" to "«",
        "raquo" to "»",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "euro" to "€",
        "pound" to "£",
        "yen" to "¥",
        "cent" to "¢",
        "times" to "×",
        "divide" to "÷",
        "plusmn" to "±",
        "rarr" to "→",
        "larr" to "←",
        "uarr" to "↑",
        "darr" to "↓",
        "eacute" to "é",
        "Eacute" to "É",
        "aacute" to "á",
        "agrave" to "à",
        "ouml" to "ö",
        "uuml" to "ü",
        "auml" to "ä",
        "ntilde" to "ñ",
        "szlig" to "ß",
        "shy" to ""
    )

    private val rfcDateFormats = listOf(
        DateTimeFormatter.RFC_1123_DATE_TIME,
        DateTimeFormatter.ofPattern(
            "EEE, d MMM uuuu HH:mm:ss z",
            Locale.US
        ),
        DateTimeFormatter.ofPattern(
            "EEE, d MMM uuuu HH:mm z",
            Locale.US
        ),
        DateTimeFormatter.ofPattern(
            "d MMM uuuu HH:mm:ss Z",
            Locale.US
        ),
        DateTimeFormatter.ofPattern(
            "d MMM uuuu HH:mm:ss z",
            Locale.US
        ),
        DateTimeFormatter.ofPattern(
            "EEE, d MMM uuuu HH:mm:ss XXX",
            Locale.US
        )
    )

    private val compactOffset = Regex("""([+-]\d{2})(\d{2})$""")

    /**
     * Parses RSS 2.0 and Atom without Android or third-party XML dependencies.
     * Malformed documents throw; invalid individual articles are skipped.
     */
    fun parse(
        xml: String,
        source: LearnSources.Source
    ): List<LiveArticle> {
        require(xml.length <= MAX_XML_LENGTH) { "Feed too large" }
        require(!forbiddenDeclarations.containsMatchIn(xml)) {
            "XML declarations are not allowed"
        }

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
        }

        // Android and desktop JVMs support different SAX feature subsets.
        // The declaration guard above and rejecting resolver remain mandatory.
        val features = mapOf(
            "http://apache.org/xml/features/disallow-doctype-decl" to true,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
            "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false
        )

        for ((feature, enabled) in features) {
            try {
                factory.setFeature(feature, enabled)
            } catch (_: Exception) {
                // Unsupported SAX feature on this runtime.
            }
        }

        val handler = FeedHandler(source)
        val reader = factory.newSAXParser().xmlReader

        reader.contentHandler = handler
        reader.errorHandler = handler
        reader.setEntityResolver { _, _ ->
            throw SAXException("External entities are disabled")
        }

        StringReader(xml.removePrefix("\uFEFF")).use { input ->
            reader.parse(InputSource(input))
        }

        return handler.articles.values.toList()
    }

    private class FeedHandler(
        private val source: LearnSources.Source
    ) : DefaultHandler() {

        val articles = LinkedHashMap<String, LiveArticle>()

        private var depth = 0
        private var itemDepth = -1
        private var itemCount = 0
        private var item: FeedItem? = null

        private var field: String? = null
        private var fieldDepth = -1
        private val text = StringBuilder()

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes
        ) {
            depth++

            if (depth > MAX_DEPTH) {
                throw SAXException("Feed nesting limit exceeded")
            }

            val name = qName.orEmpty()
                .ifBlank { localName.orEmpty() }
                .lowercase(Locale.ROOT)

            val tag = name.substringAfter(':')

            if (item == null) {
                if ((tag == "item" || tag == "entry") && itemCount < MAX_ITEMS) {
                    item = FeedItem()
                    itemDepth = depth
                    itemCount++
                }
                return
            }

            val current = item ?: return

            // Media RSS can nest thumbnails inside media:group.
            when (name) {
                "media:thumbnail" -> {
                    current.addImage(
                        attributes.getValue("url"),
                        priority = 3
                    )
                }

                "media:content" -> {
                    val medium = attributes.getValue("medium")
                    val type = attributes.getValue("type")

                    if (
                        medium.equals("image", ignoreCase = true) ||
                        type?.startsWith("image/", ignoreCase = true) == true ||
                        (medium.isNullOrBlank() && type.isNullOrBlank())
                    ) {
                        current.addImage(
                            attributes.getValue("url"),
                            priority = 2
                        )
                    }
                }
            }

            if (depth != itemDepth + 1) {
                // Preserve word boundaries in embedded XHTML summaries.
                if (field != null && tag in blockTags) appendSpace()
                return
            }

            when {
                name == "media:content" ||
                    name == "media:thumbnail" -> return

                tag == "enclosure" -> {
                    val type = attributes.getValue("type")
                    if (type?.startsWith("image/", ignoreCase = true) == true) {
                        current.addImage(
                            attributes.getValue("url"),
                            priority = 1
                        )
                    }
                    return
                }

                tag == "link" -> {
                    val href = attributes.getValue("href")
                    val rel = attributes.getValue("rel")
                        ?.lowercase(Locale.ROOT)
                    val type = attributes.getValue("type")

                    if (!href.isNullOrBlank()) {
                        when {
                            rel == "enclosure" &&
                                type?.startsWith(
                                    "image/",
                                    ignoreCase = true
                                ) == true -> {
                                current.addImage(href, priority = 1)
                            }

                            rel.isNullOrBlank() || rel == "alternate" -> {
                                if (
                                    type.isNullOrBlank() ||
                                    type.startsWith("text/html", true) ||
                                    type.startsWith("application/xhtml+xml", true)
                                ) {
                                    current.addLink(href)
                                }
                            }
                        }
                        return
                    }

                    beginField("link")
                }

                name == "content:encoded" -> beginField("content")
                name == "dc:date" -> beginField("date")

                tag in textFields -> beginField(tag)
            }
        }

        override fun characters(
            ch: CharArray,
            start: Int,
            length: Int
        ) {
            if (field == null) return

            val remaining = MAX_FIELD_LENGTH - text.length
            if (remaining > 0) {
                text.append(ch, start, minOf(length, remaining))
            }
        }

        override fun endElement(
            uri: String?,
            localName: String?,
            qName: String?
        ) {
            val tag = qName.orEmpty()
                .ifBlank { localName.orEmpty() }
                .substringAfter(':')
                .lowercase(Locale.ROOT)

            val current = item

            if (current != null) {
                if (depth == fieldDepth) {
                    val value = text.toString().trim()

                    if (value.isNotEmpty()) {
                        when (field) {
                            "title" -> current.title = value
                            "link" -> current.addLink(value)
                            "description" -> current.description = value
                            "summary" -> current.summary = value
                            "content" -> current.content = value
                            "pubdate", "published" -> current.published = value
                            "updated", "date" -> current.updated = value
                        }
                    }

                    field = null
                    fieldDepth = -1
                    text.setLength(0)
                } else if (field != null && tag in blockTags) {
                    appendSpace()
                }

                if (depth == itemDepth) {
                    val article = current.toArticle(source)

                    if (article != null) {
                        val existing = articles[article.url]

                        if (
                            existing == null ||
                            article.publishedAtMillis > existing.publishedAtMillis
                        ) {
                            articles[article.url] = article
                        }
                    }

                    item = null
                    itemDepth = -1
                }
            }

            depth--
        }

        private fun beginField(name: String) {
            field = name
            fieldDepth = depth
            text.setLength(0)
        }

        private fun appendSpace() {
            if (text.length < MAX_FIELD_LENGTH) text.append(' ')
        }

        private companion object {
            val textFields = setOf(
                "title",
                "description",
                "summary",
                "content",
                "pubdate",
                "published",
                "updated",
                "date"
            )

            val blockTags = setOf(
                "p",
                "br",
                "div",
                "li",
                "section",
                "blockquote",
                "h1",
                "h2",
                "h3"
            )
        }
    }

    private class FeedItem {

        var title = ""
        var description = ""
        var summary = ""
        var content = ""
        var published = ""
        var updated = ""

        private val links = ArrayList<String>(2)
        private val images = ArrayList<Pair<Int, String>>(3)

        fun addLink(value: String) {
            if (links.size < 8 && value.length <= 4096) {
                links.add(value.trim())
            }
        }

        fun addImage(value: String?, priority: Int) {
            if (
                !value.isNullOrBlank() &&
                value.length <= 4096 &&
                images.size < 12
            ) {
                images.add(priority to value.trim())
            }
        }

        fun toArticle(source: LearnSources.Source): LiveArticle? {
            val cleanTitle = plainText(title, MAX_TITLE_LENGTH)
            if (cleanTitle.isBlank()) return null

            val uri = links.asSequence()
                .mapNotNull { LearnSources.articleUri(it, source) }
                .firstOrNull()
                ?: return null

            val url = canonicalUrl(uri)

            val imageUrl = images
                .sortedByDescending { it.first }
                .asSequence()
                .mapNotNull { (_, value) ->
                    LearnSources.imageUri(value, source)
                }
                .map { canonicalUrl(it) }
                .firstOrNull()

            // Never retain the original HTML or full article body.
            val cleanSummary = sequenceOf(summary, description, content)
                .filter { it.isNotBlank() }
                .map { plainText(it, MAX_SUMMARY_LENGTH) }
                .firstOrNull {
                    it.isNotBlank() && !it.equals(cleanTitle, ignoreCase = true)
                }
                .orEmpty()

            val publishedAt = parseDate(published)
                .takeIf { it > 0L }
                ?: parseDate(updated)

            return LiveArticle(
                id = url,
                title = cleanTitle,
                summary = cleanSummary,
                source = source.name,
                host = uri.host.lowercase(Locale.ROOT),
                url = url,
                imageUrl = imageUrl,
                publishedAtMillis = publishedAt,
                category = source.category
            )
        }
    }

    // Mega: tracking parameters are not article identity.
    // The same story syndicated with utm_* (CoinDesk's feed
    // carries them on every link) must dedupe with its
    // clean twin, and the reader must not hand the
    // publisher a campaign tag the user never chose.
    // Content parameters (id, page, lang) are preserved.
    private val trackingParams = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "mc_cid",
        "mc_eid", "igshid", "ref_src", "ref_url", "_ga",
    )

    private fun canonicalUrl(uri: URI): String {
        // Preserve paths and content query parameters;
        // remove fragments, default ports and trackers.
        val host = uri.host.lowercase(Locale.ROOT)
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }
        val kept = uri.rawQuery.orEmpty()
            .split('&')
            .filter { part ->
                val key = part.substringBefore('=')
                    .lowercase(Locale.ROOT)
                key.isNotEmpty() &&
                    !key.startsWith("utm_") &&
                    key !in trackingParams
            }
        val query = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")

        return "https://$host$path$query"
    }

    private fun plainText(value: String, limit: Int): String {
        val decoded = decodeEntities(value)
        val stripped = htmlTags.replace(decoded, " ")
        val cleaned = unsafeText.replace(stripped, "")

        val result = whitespace.replace(cleaned, " ").trim()
        if (result.length <= limit) return result

        // Avoid splitting UTF-16 surrogate pairs or unnecessarily cutting words.
        var end = limit - 1

        if (end > 0 && Character.isHighSurrogate(result[end - 1])) {
            end--
        }

        val space = result.lastIndexOf(' ', end)

        if (space >= end - 32 && space > 0) {
            end = space
        }

        return result.substring(0, end).trimEnd() + "…"
    }

    private fun decodeEntities(value: String): String =
        htmlEntities.replace(value) { match ->
            val entity = match.groupValues[1]

            val codePoint = when {
                entity.startsWith("#x", ignoreCase = true) ->
                    entity.substring(2).toIntOrNull(16)

                entity.startsWith("#") ->
                    entity.substring(1).toIntOrNull()

                else -> null
            }

            when {
                codePoint != null &&
                    Character.isValidCodePoint(codePoint) &&
                    codePoint !in 0xD800..0xDFFF &&
                    codePoint != 0 -> String(Character.toChars(codePoint))

                else -> namedEntities[entity] ?: match.value
            }
        }

    /**
     * Unknown publication dates sort last, never as freshly published.
     * Android API < 26 requires core library desugaring for java.time.
     */
    private fun parseDate(value: String): Long {
        if (value.isBlank() || value.length > 128) return 0L

        val raw = whitespace.replace(value.trim(), " ")

        try {
            return Instant.parse(raw).toEpochMilli()
        } catch (_: java.time.DateTimeException) {
            // Try ISO offsets and RSS date formats below.
        } catch (_: ArithmeticException) {
            return 0L
        }

        if ('T' in raw) {
            val normalized = compactOffset.replace(raw) { match ->
                "${match.groupValues[1]}:${match.groupValues[2]}"
            }

            try {
                return OffsetDateTime.parse(
                    normalized,
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME
                ).toInstant().toEpochMilli()
            } catch (_: java.time.DateTimeException) {
                // Continue with RFC 822.
            } catch (_: ArithmeticException) {
                return 0L
            }
        }

        for (formatter in rfcDateFormats) {
            try {
                return ZonedDateTime.parse(raw, formatter)
                    .toInstant()
                    .toEpochMilli()
            } catch (_: java.time.DateTimeException) {
                // Try the next supported format.
            } catch (_: ArithmeticException) {
                return 0L
            }
        }

        return 0L
    }
}

class LearnFeedService(
    private val fetcher: suspend (String) -> String,
    private val clock: () -> Long = System::currentTimeMillis
) {

    companion object {
        const val TTL_MILLIS = 15L * 60L * 1000L
        const val MAX_ARTICLES = 120

        /** Mega: one prolific feed (Ethereum Foundation
         *  ships its whole 653-item archive, Defiant/
         *  Bankless 100 each) must not flood the merged
         *  list and push every other source out of the
         *  cap. 20/source × 11 sources still fills 120
         *  with headroom for dead feeds. */
        const val MAX_PER_SOURCE = 20

        /**
         * Mega dedupe/quality merge, pure for tests:
         * newest first (future-dated items clamped to
         * [nowMillis] so a broken/spam date cannot pin
         * itself to the top forever), deduped by URL and
         * by normalised-title fingerprint (the same wire
         * headline from two publishers is one story —
         * the newest copy wins), capped per source, then
         * capped overall. Undated items (0) sort last.
         */
        fun mergeArticles(
            articles: List<LiveArticle>,
            nowMillis: Long,
        ): List<LiveArticle> {
            val sorted = articles.sortedByDescending {
                minOf(it.publishedAtMillis, nowMillis)
            }
            val seenUrls = HashSet<String>()
            val seenTitles = HashSet<String>()
            val seenTokenSets = mutableListOf<Set<String>>()
            val perSource = HashMap<String, Int>()
            val out = ArrayList<LiveArticle>(MAX_ARTICLES)
            for (article in sorted) {
                if (out.size >= MAX_ARTICLES) break
                if (!seenUrls.add(article.url)) continue
                val fingerprint = titleFingerprint(article.title)
                // Short generic titles ("Bitcoin") are not
                // identity; only headline-length fingerprints
                // dedupe across publishers.
                if (fingerprint.length >= 24 &&
                    !seenTitles.add(fingerprint)
                ) {
                    continue
                }
                // BH-111/113: the same wire story re-headlined
                // by another publisher (Paribu x2, BitGo x3)
                // survived exact-fingerprint dedupe. A high
                // significant-word overlap is the same story.
                val tokens = titleTokens(article.title)
                if (tokens.size >= 4 &&
                    seenTokenSets.any { sameStory(it, tokens) }
                ) {
                    continue
                }
                if (tokens.size >= 4) seenTokenSets += tokens
                val count = perSource[article.source] ?: 0
                if (count >= MAX_PER_SOURCE) continue
                perSource[article.source] = count + 1
                out += article
            }
            return out
        }

        /** Lowercase alphanumerics only: punctuation,
         *  spacing and case differences between
         *  publishers do not make two stories. */
        fun titleFingerprint(title: String): String =
            title.lowercase(Locale.ROOT)
                .filter { it.isLetterOrDigit() }

        private val TITLE_STOPWORDS = setOf(
            "the", "a", "an", "to", "of", "in", "on", "for",
            "and", "with", "as", "at", "by", "is", "are",
            "after", "over", "says", "say",
        )

        /** Significant title words for same-story matching. */
        fun titleTokens(title: String): Set<String> =
            title.lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9]+"))
                .filter {
                    (it.length >= 3 || it.all { c -> c.isDigit() }) &&
                        it !in TITLE_STOPWORDS
                }
                .toSet()

        /** Jaccard overlap >= 0.6 over significant words. */
        fun sameStory(a: Set<String>, b: Set<String>): Boolean {
            if (a.isEmpty() || b.isEmpty()) return false
            // Headlines differing in their numbers are
            // different stories ("...number 3..." vs 4, a
            // $90k vs $100k print), however alike the words.
            val numsA = a.filter { t -> t.all { it.isDigit() } }.toSet()
            val numsB = b.filter { t -> t.all { it.isDigit() } }.toSet()
            if (numsA.isNotEmpty() && numsB.isNotEmpty() &&
                numsA != numsB
            ) {
                return false
            }
            val shared = a.intersect(b).size
            val union = a.union(b).size
            return shared * 5 >= union * 3
        }
    }

    private data class Snapshot(
        val articles: List<LiveArticle> = emptyList(),
        val bySource: Map<String, List<LiveArticle>> = emptyMap(),
        val updatedAt: Long? = null,
        val error: String? = null,
        val generation: Long = 0L,
        val refreshFailed: Boolean = false
    )

    private data class FeedResult(
        val source: LearnSources.Source,
        val articles: List<LiveArticle>?
    )

    private val refreshMutex = Mutex()

    @Volatile
    private var snapshot = Snapshot()

    /**
     * Null until at least one source has successfully returned valid articles.
     * Failed refreshes never advance this timestamp.
     */
    val lastUpdatedAt: Long?
        get() = snapshot.updatedAt

    /**
     * Non-null for partial or complete refresh failures.
     * Never exposes raw network errors or feed-supplied error text.
     */
    val lastError: String?
        get() = snapshot.error

    val cachedArticles: List<LiveArticle>
        get() = snapshot.articles

    /**
     * BH-113: search must cover everything fetched, not only
     * the merged display cap (120 / 20-per-source). This is
     * every source's fetched list, deduped by URL, newest
     * first.
     */
    val searchableArticles: List<LiveArticle>
        get() = snapshot.bySource.values.flatten()
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAtMillis }

    val isStale: Boolean
        get() = !isFresh(snapshot)

    /**
     * The fetcher owns HTTP headers, timeouts, response-size limits and
     * redirect policy. It must throw for non-success HTTP responses.
     *
     * Success: fresh articles, or the current unexpired cache.
     * Partial success: fresh articles merged with cached failed sources.
     * Total failure: Result.failure; cachedArticles remains available.
     * The caller can use bundled articles when cachedArticles is empty.
     */
    suspend fun refresh(
        force: Boolean = false
    ): Result<List<LiveArticle>> {
        val observed = snapshot

        if (!force && isFresh(observed)) {
            return Result.success(observed.articles)
        }

        return refreshMutex.withLock {
            val current = snapshot

            // A concurrent refresh completed while this request was waiting.
            // Forced callers share that result instead of fetching twice.
            if (current.generation != observed.generation) {
                return@withLock resultOf(current)
            }

            if (!force && isFresh(current)) {
                return@withLock Result.success(current.articles)
            }

            val results = supervisorScope {
                LearnSources.all.map { source ->
                    async(Dispatchers.IO) {
                        fetchSource(source)
                    }
                }.awaitAll()
            }

            val successful = results.filter { it.articles != null }
            val failedCount = results.size - successful.size

            if (successful.isEmpty()) {
                val failed = current.copy(
                    error = "Couldn't update articles",
                    generation = current.generation + 1L,
                    refreshFailed = true
                )

                snapshot = failed
                return@withLock resultOf(failed)
            }

            val bySource = current.bySource.toMutableMap()

            for (result in successful) {
                bySource[result.source.name] = result.articles.orEmpty()
            }

            val merged = mergeArticles(
                bySource.values.flatten(), clock(),
            )

            val next = Snapshot(
                articles = merged,
                bySource = bySource.toMap(),
                updatedAt = clock(),
                error = when (failedCount) {
                    0 -> null
                    1 -> "1 source unavailable"
                    else -> "$failedCount sources unavailable"
                },
                generation = current.generation + 1L,
                refreshFailed = false
            )

            snapshot = next

            Result.success(next.articles)
        }
    }

    /**
     * Pass live and bundled articles together to search both collections.
     * All query tokens must match; tokens can match different fields.
     * Original ordering is preserved.
     */
    fun search(
        articles: List<LiveArticle>,
        query: String
    ): List<LiveArticle> {
        val tokens = query.trim()
            .lowercase(Locale.ROOT)
            .split(SEARCH_WHITESPACE)
            .filter { it.isNotBlank() }
            .distinct()

        if (tokens.isEmpty()) return articles

        // Mega: all tokens must still match (a miss is a
        // miss), but headline hits rank above summary-only
        // hits — with 11 sources a summary mention from a
        // prolific feed buried the actual story. Recency
        // (input order) breaks ties. Host is searchable so
        // "blockworks.com" finds its source.
        return articles.withIndex().mapNotNull { (index, article) ->
            val title = article.title.lowercase(Locale.ROOT)
            val searchable = buildString {
                append(title)
                append(' ')
                append(article.summary)
                append(' ')
                append(article.source)
                append(' ')
                append(article.category)
                append(' ')
                append(article.host)
            }.lowercase(Locale.ROOT)
            if (!tokens.all { searchable.contains(it) }) {
                null
            } else {
                Triple(
                    tokens.count { title.contains(it) },
                    index,
                    article,
                )
            }
        }.sortedWith(
            compareByDescending<Triple<Int, Int, LiveArticle>> { it.first }
                .thenBy { it.second },
        ).map { it.third }
    }

    private suspend fun fetchSource(
        source: LearnSources.Source
    ): FeedResult {
        return try {
            val xml = fetcher(source.feedUrl)
            val articles = RssParser.parse(xml, source)
                .sortedByDescending { it.publishedAtMillis }
                .take(MAX_ARTICLES)

            // An empty or incompatible feed must not erase a useful cache.
            FeedResult(
                source = source,
                articles = articles.takeIf { it.isNotEmpty() }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FeedResult(source, null)
        }
    }

    private fun isFresh(value: Snapshot): Boolean {
        val updatedAt = value.updatedAt ?: return false
        val age = clock() - updatedAt

        // Clock corrections must not keep the cache fresh indefinitely.
        return value.articles.isNotEmpty() && age in 0L until TTL_MILLIS
    }

    private fun resultOf(value: Snapshot): Result<List<LiveArticle>> =
        if (value.refreshFailed) {
            Result.failure(
                LearnFeedException(value.error ?: "Couldn't update articles")
            )
        } else {
            Result.success(value.articles)
        }
}

class LearnFeedException(message: String) : Exception(message)

private val SEARCH_WHITESPACE = Regex("""[\s\u00A0]+""")

/** App-wide live Learn service: one cache, one in-flight
 *  refresh, shared by the Browser block and Learn screen. */
object LearnLive {
    // Batch 10: publicHostsOnly — every redirect hop of a
    // feed fetch must stay https on a public host (the
    // batch-9 guard), so no feed can downgrade to http or
    // bounce to a LAN address. All eleven sources are https
    // public hosts; a source that stops being one fails
    // honestly and the others still publish.
    private val http = com.bawa.wallet.net.HouseHttp
        .client(10, 20, publicHostsOnly = true)

    val service = LearnFeedService(fetcher = { url ->
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                .header("User-Agent", com.bawa.wallet.net.MarketHttp.USER_AGENT)
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                com.bawa.wallet.net.MarketHttp.ensureSuccess(
                    response.code, response.header("Retry-After"), url,
                    System.currentTimeMillis(),
                )
                val body = response.body ?: throw IllegalStateException("empty feed")
                // Feed size cap: a hostile/broken feed cannot
                // balloon memory (largest verified feed ~540 KB).
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > 2_000_000) {
                            throw IllegalStateException("feed too large")
                        }
                    }
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        }
    })
}
