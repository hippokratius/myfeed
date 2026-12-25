package de.hippokratius.myfeed.fetch

import de.hippokratius.myfeed.core.reading.ArticleExtractor
import de.hippokratius.myfeed.data.ArticleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Stufe 2 des Lesemodus: lädt den Artikel-URL, extrahiert den Volltext über
 * [ArticleExtractor] (Readability-lite) und liefert das HTML-Fragment für die
 * Leseansicht. Netzwerkfehler, Bot-Blocker und Paywalls liefern null – der
 * Aufrufer zeigt dann die Feed-Beschreibung oder einen Browser-Hinweis.
 */
class ArticleContentFetcher(private val httpClient: OkHttpClient) {

    suspend fun fetchFullText(article: ArticleEntity): String? = withContext(Dispatchers.IO) {
        if (article.link.isBlank()) return@withContext null
        try {
            httpClient.newCall(buildRequest(article.link)).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                val source = body.source()
                if (source.request(MAX_RESPONSE_BYTES + 1L)) {
                    return@withContext null
                }
                val bytes = source.buffer.readByteArray()
                val charset = body.contentType()?.charset() ?: Charsets.UTF_8
                ArticleExtractor.extract(String(bytes, charset))
            }
        } catch (e: Exception) {
            null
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
