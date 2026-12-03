package de.hippokratius.myfeed.core.reading

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArticleExtractorTest {

    /** Deutlich über der Mindestlänge von 200 Zeichen. */
    private val longText = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. ".repeat(12)

    @Test
    fun `removes nav and footer and picks the article block`() {
        val html = """
            <html><head><title>Seite</title></head>
            <body>
              <nav><a href="/">Start</a> | <a href="/impressum">Impressum</a></nav>
              <article><h1>Titel</h1><p>$longText</p></article>
              <footer>Copyright 2026</footer>
            </body></html>
        """.trimIndent()

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Titel"))
        assertTrue(result.contains("Lorem ipsum"))
        assertTrue(!result.contains("Start"))
        assertTrue(!result.contains("Copyright"))
    }

    @Test
    fun `content div is preferred over the page frame`() {
        val html = """
            <html><body>
              <div class="site"><p>Seitenleiste mit viel Text</p></div>
              <div class="post-content"><p>$longText</p></div>
            </body></html>
        """.trimIndent()

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Lorem ipsum"))
        assertTrue(!result.contains("Seitenleiste"))
    }

    @Test
    fun `falls back to the cleaned body without article markers`() {
        val html = "<html><body><p>$longText</p></body></html>"

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Lorem ipsum"))
    }

    @Test
    fun `returns null for empty or too short input`() {
        assertNull(ArticleExtractor.extract(null))
        assertNull(ArticleExtractor.extract(""))
        assertNull(ArticleExtractor.extract("  "))
        assertNull(ArticleExtractor.extract("<html><body><p>Kurz</p></body></html>"))
    }
}
