package de.hippokratius.myfeed.core.reading

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun `prefers precise content block and drops article chrome`() {
        // Aufbau wie bei Caschys Blog: <article> mit Kategorie, Titel, Byline,
        // entry-inner (Artikeltext + Affiliate-Kasten + Lesezeichen-Leiste) und
        // Tags/Bio am Rand.
        val html = """
            <html><body>
            <article class="post-1360712 post type-post">
              <div class="post-category"><a href="/category/e-mobility/">Mobility</a></div>
              <h1 class="post-title">Park + Ride im Test</h1>
              <p class="post-byline">von André Westphal <time>25. Dez. 2026</time></p>
              <div class="entry themeform">
                <div class="entry-inner">
                  <p>$longText</p>
                  <h2>Zwischenüberschrift</h2>
                  <p>$longText</p>
                  <div class="aawp"><div class="aawp-product"><span class="aawp-product__title">Bestseller Produkt</span> 15,94 EUR <a>Bei Amazon ansehen</a></div></div>
                  <div class="cb-bookmark-container">☆ Merken 🔗 Link kopieren 📋 Lesezeichen</div>
                  <p class="aawp-disclaimer">Hinweis: Dieser Artikel enthält Affiliate-Links.</p>
                </div>
                <div class="clear">Tags: <a href="/tag/digitalstaat/">Digitalstaat</a></div>
              </div>
              <div class="bio-content">Carsten Knobloch Hallo, ich bin Caschy!</div>
            </article>
            </body></html>
        """.trimIndent()

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Lorem ipsum"))
        assertTrue(result.contains("Zwischenüberschrift"))
        assertFalse(result.contains("Mobility"))
        assertFalse(result.contains("von André"))
        assertFalse(result.contains("Bestseller"))
        assertFalse(result.contains("Merken"))
        assertFalse(result.contains("Affiliate"))
        assertFalse(result.contains("Tags:"))
        assertFalse(result.contains("ich bin Caschy"))
    }

    @Test
    fun `removes share and related blocks from an article`() {
        val html = """
            <html><body>
            <article>
              <div class="entry-content">
                <p>$longText</p>
                <div class="sharedaddy"><h3>Teilen:</h3><a>X</a> <a>Facebook</a></div>
                <div class="related-posts"><a>Anderer Artikel</a></div>
                <div id="comments"><div class="comment-body">Kommentar von Leser</div></div>
              </div>
            </article>
            </body></html>
        """.trimIndent()

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Lorem ipsum"))
        assertFalse(result.contains("Teilen:"))
        assertFalse(result.contains("Anderer Artikel"))
        assertFalse(result.contains("Kommentar von Leser"))
    }

    @Test
    fun `keeps content when a wrapper only carries a layout class`() {
        // Seiten-Wrapper mit "sidebar" im Klassennamen darf den Artikel nicht
        // mitreißen: solche Layout-Blöcke werden nur entfernt, wenn sie klein sind.
        val html = """
            <html><body>
            <div class="content-sidebar-wrap">
              <article><p>$longText</p></article>
              <div class="sidebar"><p>Werbe-Sidebar</p></div>
            </div>
            </body></html>
        """.trimIndent()

        val result = assertNotNull(ArticleExtractor.extract(html))
        assertTrue(result.contains("Lorem ipsum"))
        assertFalse(result.contains("Werbe-Sidebar"))
    }

    @Test
    fun `returns null for empty or too short input`() {
        assertNull(ArticleExtractor.extract(null))
        assertNull(ArticleExtractor.extract(""))
        assertNull(ArticleExtractor.extract("  "))
        assertNull(ArticleExtractor.extract("<html><body><p>Kurz</p></body></html>"))
    }
}
