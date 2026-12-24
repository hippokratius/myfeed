package de.hippokratius.myfeed.fetch

import android.util.Log
import de.hippokratius.myfeed.core.catalog.FeedUrls
import de.hippokratius.myfeed.core.discovery.DiscoveredFeed
import de.hippokratius.myfeed.core.discovery.FeedLinkFinder
import de.hippokratius.myfeed.core.model.ParsedFeed
import de.hippokratius.myfeed.core.paywall.PaywallDetector
import de.hippokratius.myfeed.core.rss.RssXmlParser
import de.hippokratius.myfeed.data.ArticleDao
import de.hippokratius.myfeed.data.ArticleEntity
import de.hippokratius.myfeed.data.FeedDao
import de.hippokratius.myfeed.data.FeedEntity
import de.hippokratius.myfeed.data.Origin
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Ergebnis der Auflösung einer Nutzereingabe im "Feed hinzufügen"-Dialog. */
sealed class FeedResolution {
    /** Die eingegebene URL ist selbst ein Feed. */
    data class Direct(val url: String, val feed: ParsedFeed) : FeedResolution()

    /** Die URL ist eine HTML-Seite mit mindestens einem verifizierten Feed. */
    data class Discovered(val candidates: List<DiscoveredFeed>) : FeedResolution()

    /** Seite geladen, aber kein funktionierender Feed gefunden. */
    data object NoFeedsFound : FeedResolution()
}

/** IOException mit HTTP-Statuscode, um gezielt auf Bot-Blocker (403 & Co.) reagieren zu können. */
private class HttpStatusException(val code: Int, url: String) :
    java.io.IOException("HTTP $code für $url")

/**
 * RSS-Fetching für das lokale Backend: lädt alle lokalen Feeds und aktualisiert
 * die Datenbank. Die Feed-Discovery ([resolveFeedInput]) wird auch vom
 * Nextcloud-Backend genutzt (Website-URL → konkrete Feed-URL, dann POST an den
 * Server). Nachverarbeitung (Aufbewahrung, Gruppen, Widget) macht der
 * [SyncPostProcessor].
 */
class FeedSyncer(
    private val feedDao: FeedDao,
    private val articleDao: ArticleDao,
    val httpClient: OkHttpClient,
    private val thumbnailStore: ThumbnailStore,
    private val faviconResolver: FaviconResolver,
) {

    /** Für die Feed-Suche im Dialog: harte Gesamtdauer pro Request statt Minuten-Timeouts. */
    private val discoveryClient: OkHttpClient = httpClient.newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Löst die Nutzereingabe aus dem "Feed hinzufügen"-Dialog auf: Ist die URL selbst ein
     * Feed, kommt [FeedResolution.Direct] zurück. Ist es eine HTML-Seite, werden dort
     * verlinkte Feeds gesucht (Fallback: gängige Pfade wie /feed), verifiziert und als
     * Vorschläge geliefert. Ein fehlendes Scheme wird mit https:// ergänzt.
     * Wirft IOException bei Netzwerkfehlern, IllegalArgumentException bei kaputter URL.
     */
    suspend fun resolveFeedInput(input: String): FeedResolution = withContext(Dispatchers.IO) {
        val url = input.trim().let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        }

        val (bytes, headerCharset, finalUrl) = runCatching { fetchPage(url) }
            .recoverCatching { error ->
                // Manche Seiten blocken unbekannte User-Agents: einmal als Browser nachfassen.
                if (error is HttpStatusException && error.code in BROWSER_UA_RETRY_CODES) {
                    fetchPage(url, browserUa = true)
                } else {
                    throw error
                }
            }
            .getOrElse { error ->
                // Startseite nicht ladbar: gängige Feed-Pfade probieren, bevor der
                // Fehler an die UI geht (der Feed-Endpunkt ist oft nicht geblockt).
                val fallback = FeedLinkFinder.commonFeedPaths(url).map { DiscoveredFeed(it) }
                val verified = verifyCandidates(fallback, mutableSetOf())
                if (verified.isEmpty()) throw error
                return@withContext FeedResolution.Discovered(verified)
            }

        // Weiche nach Inhalt, nicht nach Content-Type: manche Feeds kommen als text/html.
        val direct = runCatching { RssXmlParser.parse(ByteArrayInputStream(bytes)) }.getOrNull()
        if (direct != null) {
            return@withContext FeedResolution.Direct(url, direct)
        }

        // Content-Type ohne charset-Angabe: Deklaration aus dem Seitenkopf lesen (Umlaute!).
        val charset = headerCharset
            ?: FeedLinkFinder.detectCharset(String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1))
                ?.let { name -> runCatching { charset(name) }.getOrNull() }
            ?: Charsets.UTF_8

        val triedUrls = mutableSetOf<String>()
        var verified = verifyCandidates(FeedLinkFinder.find(String(bytes, charset), finalUrl), triedUrls)
        if (verified.isEmpty()) {
            // Nichts (Funktionierendes) deklariert: gängige Pfade an der Site-Root probieren.
            val fallback = FeedLinkFinder.commonFeedPaths(finalUrl).map { DiscoveredFeed(it) }
            verified = verifyCandidates(fallback, triedUrls)
        }

        if (verified.isEmpty()) FeedResolution.NoFeedsFound else FeedResolution.Discovered(verified)
    }

    /** Lädt Kandidaten parallel und behält nur parsebare Feeds, ohne Alias-Duplikate. */
    private suspend fun verifyCandidates(
        candidates: List<DiscoveredFeed>,
        triedUrls: MutableSet<String>,
    ): List<DiscoveredFeed> = coroutineScope {
        // requestKey (nicht canonical) behält "www.", damit nackte und www.-Variante
        // beide geladen werden; identische Feeds fallen unten über die Content-Signatur weg.
        val fresh = candidates.filter { triedUrls.add(FeedUrls.requestKey(it.url)) }
        val fetched = fresh.map { candidate ->
            async { candidate to runCatching { fetchAndParse(candidate.url, discoveryClient) }.getOrNull() }
        }.awaitAll()

        val seenContent = mutableSetOf<String>()
        buildList {
            for ((candidate, parsed) in fetched) {
                if (parsed == null) continue
                // Alias-Pfade (z. B. /rss als Redirect auf /rss.xml) liefern identische
                // Einträge; unterschiedliche Feeds unterscheiden sich in der GUID-Liste.
                val signature = parsed.items.joinToString("|") { it.guid }
                    .ifBlank { parsed.title ?: candidate.url }
                if (!seenContent.add(signature)) continue
                add(DiscoveredFeed(candidate.url, candidate.title ?: parsed.title))
            }
        }
    }

    /** Lädt alle lokalen Feeds und schreibt neue Artikel in die Datenbank. */
    suspend fun fetchAllLocalFeeds() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        for (feed in feedDao.getByOrigin(Origin.LOCAL)) {
            runCatching { syncFeed(feed, now) }
                .onFailure { Log.w(TAG, "Feed ${feed.url} konnte nicht geladen werden", it) }
        }
    }

    private suspend fun syncFeed(feed: FeedEntity, now: Long) {
        val parsed = fetchAndParse(feed.url)

        if (feed.title.isBlank() && !parsed.title.isNullOrBlank()) {
            feedDao.updateTitle(feed.id, parsed.title!!)
        }
        val sourceTitle = feed.title.ifBlank { parsed.title ?: feed.url }

        // Feed-Logo aktualisieren: deklariertes Logo, sonst Favicon-Fallback
        // (Startseite → /manifest.json → /favicon.ico). Neu laden, wenn das Icon
        // fehlt oder sich die deklarierte Quelle geändert hat.
        val iconNeedsRefresh =
            feed.iconPath == null || (parsed.iconUrl != null && parsed.iconUrl != feed.iconUrl)
        if (iconNeedsRefresh) {
            val resolved = faviconResolver.resolve(feed.id, feed.url, parsed.iconUrl)
            if (resolved != null && (resolved.url != feed.iconUrl || feed.iconPath == null)) {
                feedDao.updateIcon(feed.id, resolved.url, resolved.path)
            }
        }

        val articles = parsed.items.map { item ->
            ArticleEntity(
                feedId = feed.id,
                sourceTitle = sourceTitle,
                guid = item.guid,
                title = item.title,
                link = item.link,
                imageUrl = item.imageUrl,
                thumbPath = null,
                contentHtml = item.descriptionHtml,
                paywall = PaywallDetector.isLikelyPaywalled(item.title, item.link, item.descriptionHtml),
                publishedAt = item.publishedAtMillis ?: now,
                fetchedAt = now,
                groupId = null,
                origin = Origin.LOCAL,
            )
        }
        articleDao.insertAll(articles)
    }

    /** Lädt die Seite für die Feed-Suche komplett in den Speicher (Bytes, Header-Charset, End-URL). */
    private fun fetchPage(url: String, browserUa: Boolean = false): Triple<ByteArray, java.nio.charset.Charset?, String> =
        discoveryClient.newCall(buildRequest(url, ACCEPT_DISCOVERY, browserUa)).execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, url)
            }
            val body = response.body ?: throw java.io.IOException("Leere Antwort für $url")
            val source = body.source()
            if (source.request(MAX_RESPONSE_BYTES + 1L)) {
                throw java.io.IOException("Antwort größer als $MAX_RESPONSE_BYTES Bytes für $url")
            }
            Triple(
                source.buffer.readByteArray(),
                body.contentType()?.charset(),
                response.request.url.toString(),
            )
        }

    private fun fetchAndParse(url: String, client: OkHttpClient = httpClient): ParsedFeed {
        return try {
            fetchAndParseOnce(url, client, browserUa = false)
        } catch (e: HttpStatusException) {
            // Bot-Blocker lassen den Feed-Endpunkt oft nur für Browser-Kennungen durch.
            if (e.code in BROWSER_UA_RETRY_CODES) {
                fetchAndParseOnce(url, client, browserUa = true)
            } else {
                throw e
            }
        }
    }

    private fun fetchAndParseOnce(url: String, client: OkHttpClient, browserUa: Boolean): ParsedFeed {
        return client.newCall(buildRequest(url, ACCEPT_FEED, browserUa)).execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, url)
            }
            val body = response.body ?: throw java.io.IOException("Leere Antwort für $url")
            RssXmlParser.parse(body.byteStream())
        }
    }

    private fun buildRequest(url: String, accept: String, browserUa: Boolean = false): Request = Request.Builder()
        .url(url)
        .header("User-Agent", if (browserUa) BROWSER_USER_AGENT else USER_AGENT)
        .header("Accept", accept)
        .build()

    companion object {
        private const val TAG = "FeedSyncer"
        const val USER_AGENT = "MyFeed/1.0 (+https://github.com/hippokratius/kveasitso-rss)"

        /** Zweitversuch als Browser, wenn ein Server die eigene Kennung ablehnt. */
        internal const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private val BROWSER_UA_RETRY_CODES = setOf(401, 403, 406)
        private const val ACCEPT_FEED =
            "application/rss+xml, application/atom+xml, application/xml, text/xml, */*"
        private const val ACCEPT_DISCOVERY = "$ACCEPT_FEED, text/html"
        private const val MAX_RESPONSE_BYTES = 10L * 1024 * 1024
    }
}
