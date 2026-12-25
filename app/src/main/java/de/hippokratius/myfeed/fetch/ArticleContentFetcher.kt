package de.hippokratius.myfeed.fetch

import de.hippokratius.myfeed.core.paywall.PaywallDetector
import de.hippokratius.myfeed.core.reading.ArticleExtractor
import de.hippokratius.myfeed.data.ArticleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Ergebnis des Volltext-Nachladens: das extrahierte HTML-Fragment für die
 * Leseansicht (null, wenn nichts Brauchbares extrahiert werden konnte) und ob
 * die geladene Seite selbst auf eine Bezahlschranke hindeutet.
 */
data class FullTextResult(
    val html: String?,
    val pagePaywall: Boolean,
)

/**
 * Stufe 2 des Lesemodus: lädt den Artikel-URL, extrahiert den Volltext über
 * [ArticleExtractor] (Readability-lite) und liefert das HTML-Fragment für die
 * Leseansicht. Netzwerkfehler, Bot-Blocker und Paywalls liefern kein Fragment –
 * der Aufrufer zeigt dann die Feed-Beschreibung oder einen Browser-Hinweis.
 * Erkennt [PaywallDetector] auf der Seite eine Bezahlschranke, meldet
 * [FullTextResult.pagePaywall] das an den Aufrufer (Paywall-Tracker).
 */
class ArticleContentFetcher(private val httpClient: OkHttpClient) {

    suspend fun fetchFullText(article: ArticleEntity): FullTextResult = withContext(Dispatchers.IO) {
        if (article.link.isBlank()) return@withContext FullTextResult(null, false)
        try {
            httpClient.newCall(buildRequest(article.link)).execute().use { response ->
                if (!response.isSuccessful) return@withContext FullTextResult(null, false)
                val body = response.body ?: return@withContext FullTextResult(null, false)
                val source = body.source()
                if (source.request(MAX_RESPONSE_BYTES + 1L)) {
                    return@withContext FullTextResult(null, false)
                }
                val bytes = source.buffer.readByteArray()
                val charset = body.contentType()?.charset() ?: Charsets.UTF_8
                val pageHtml = String(bytes, charset)
                val pagePaywall = PaywallDetector.detectInPage(pageHtml) != null
                FullTextResult(ArticleExtractor.extract(pageHtml), pagePaywall)
            }
        } catch (e: Exception) {
            FullTextResult(null, false)
        }
    }

    private fun buildRequest(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", FeedSyncer.BROWSER_USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .build()

    companion object {
        private const val MAX_RESPONSE_BYTES = 5L * 1024 * 1024
    }
}
