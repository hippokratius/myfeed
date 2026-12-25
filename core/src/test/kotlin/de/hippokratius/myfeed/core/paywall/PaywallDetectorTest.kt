package de.hippokratius.myfeed.core.paywall

import de.hippokratius.myfeed.core.paywall.PaywallDetector.Signal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaywallDetectorTest {

    // ---- Titel ----

    @Test
    fun `brand plus prefix in title is detected`() {
        assertEquals(
            Signal.TITLE_MARKER,
            PaywallDetector.detect("SPIEGEL+ So teuer wird das Heizen", "https://www.spiegel.de/a-1", null),
        )
        assertEquals(
            Signal.TITLE_MARKER,
            PaywallDetector.detect("heise+ | Neue Regeln für Router", "https://www.heise.de/hintergrund/x.html", null),
        )
    }

    @Test
    fun `generic brand plus prefix in title is detected`() {
        // Marke mit "+" ist nicht in der Liste, muss aber über das generische
        // Präfix-Muster erkannt werden.
        assertEquals(
            Signal.TITLE_MARKER,
            PaywallDetector.detect("VOLKSBLATT+ Der neue Haushalt", "https://example.com/x", null),
        )
        // Ohne "Plus"-Kürzel bleibt es ein normaler Titel.
        assertNull(PaywallDetector.detect("VOLKSBLATT Der neue Haushalt", "https://example.com/x", null))
    }

    @Test
    fun `title suffix markers are detected`() {
        assertEquals(Signal.TITLE_MARKER, PaywallDetector.detect("Analyse zum Wahlergebnis (Abo)", "https://example.com/a", null))
        assertEquals(Signal.TITLE_MARKER, PaywallDetector.detect("Kommentar zur Lage | +", "https://example.com/b", null))
        assertEquals(Signal.TITLE_MARKER, PaywallDetector.detect("Die neue Steuer – Premium", "https://example.com/c", null))
    }

    @Test
    fun `ordinary titles are not flagged`() {
        assertNull(PaywallDetector.detect("iPhone 17 Plus im Test", "https://example.com/iphone", null))
        assertNull(PaywallDetector.detect("C++ | Einführung für Anfänger", "https://example.com/cpp", null))
        assertNull(PaywallDetector.detect("So funktioniert die Paywall bei Zeitungen", "https://example.com/paywall", null))
        assertNull(PaywallDetector.detect("Newsletter abonnieren und nichts verpassen", "https://example.com/news", null))
    }

    @Test
    fun `blank inputs are not flagged`() {
        assertFalse(PaywallDetector.isLikelyPaywalled("", "", null))
        assertFalse(PaywallDetector.isLikelyPaywalled("   ", "   ", "  "))
    }

    // ---- URL ----

    @Test
    fun `url path marker is detected`() {
        assertEquals(
            Signal.URL_MARKER,
            PaywallDetector.detect("Ruhiger Titel", "https://www.spiegel.de/plus/ruhiger-titel-a-123", null),
        )
        assertEquals(
            Signal.URL_MARKER,
            PaywallDetector.detect("Ruhiger Titel", "https://example.com/premium/artikel-42", null),
        )
        assertEquals(
            Signal.URL_MARKER,
            PaywallDetector.detect("Ruhiger Titel", "https://example.com/artikel?paywall=1", null),
        )
    }

    @Test
    fun `ordinary urls are not flagged`() {
        assertNull(PaywallDetector.detect("Ruhiger Titel", "https://example.com/2026/05/ruhiger-titel/", null))
        assertNull(PaywallDetector.detect("Ruhiger Titel", "https://example.com/plusminus-artikel", null))
    }

    // ---- Feed-Beschreibung ----

    @Test
    fun `teaser with subscriber notice is detected`() {
        val teaser = "<p>Dieser Artikel ist nur für Abonnenten lesbar.</p>"
        assertEquals(
            Signal.CONTENT_MARKER,
            PaywallDetector.detect("Analyse", "https://example.com/a", teaser),
        )
    }

    @Test
    fun `teaser with continue-reading notice is detected`() {
        val teaser = "<p>Weiterlesen mit dem Plus-Abo – jetzt freischalten.</p>"
        assertEquals(
            Signal.CONTENT_MARKER,
            PaywallDetector.detect("Bericht", "https://example.com/b", teaser),
        )
        assertEquals(
            Signal.CONTENT_MARKER,
            PaywallDetector.detect("Report", "https://example.com/c", "<p>Subscribe to continue reading</p>"),
        )
    }

    @Test
    fun `newsletter call to action is not a paywall`() {
        val teaser = "<p>Jetzt den täglichen Newsletter kostenlos abonnieren!</p>"
        assertNull(PaywallDetector.detect("Nachrichten des Tages", "https://example.com/d", teaser))
    }

    @Test
    fun `long full text mentioning subscription terms is not flagged`() {
        // Der Feed liefert den ganzen Artikel – ein Abo-Begriff im Fließtext ist
        // dann kein Paywall-Hinweis (z. B. Artikel über Streaming-Dienste).
        val body = "<p>Das werbefreie Paket ist nur für Abonnenten buchbar.</p>" +
            "<p>Weiterlesen mit dem Plus-Abo lohnt sich für Vielseher nicht immer.</p>".repeat(12)
        assertTrue(body.length > 600)
        assertNull(PaywallDetector.detect("Streaming-Preise im Vergleich", "https://example.com/e", body))
    }

    // ---- Artikel-Seite ----

    @Test
    fun `page meta content_tier locked is detected`() {
        val html = """<html><head><meta property="article:content_tier" content="locked"></head><body>Text</body></html>"""
        assertEquals(Signal.PAGE_META, PaywallDetector.detectInPage(html))
    }

    @Test
    fun `page meta content_tier free overrides other markers`() {
        val html = """<html><head><meta property="article:content_tier" content="free"></head>
            <body><div class="paywall">Anmelden</div></body></html>"""
        assertNull(PaywallDetector.detectInPage(html))
    }

    @Test
    fun `page meta tag with name attribute in reversed attribute order is detected`() {
        val html = """<meta content="locked" name="article:content_tier" />"""
        assertEquals(Signal.PAGE_META, PaywallDetector.detectInPage(html))
    }

    @Test
    fun `schema org isAccessibleForFree false is detected`() {
        val html = """<script type="application/ld+json">{"@type":"NewsArticle","isAccessibleForFree":false}</script>"""
        assertEquals(Signal.PAGE_JSON_LD, PaywallDetector.detectInPage(html))
        val htmlUpper = """<script type="application/ld+json">{"isAccessibleForFree":"False"}</script>"""
        assertEquals(Signal.PAGE_JSON_LD, PaywallDetector.detectInPage(htmlUpper))
    }

    @Test
    fun `schema org isAccessibleForFree true is not flagged`() {
        val html = """<script type="application/ld+json">{"@type":"NewsArticle","isAccessibleForFree":true}</script><p>Text</p>"""
        assertNull(PaywallDetector.detectInPage(html))
    }

    @Test
    fun `page html paywall class is detected`() {
        val html = """<html><body><div class="paywall-notice">Bitte abonnieren</div></body></html>"""
        assertEquals(Signal.PAGE_HTML_MARKER, PaywallDetector.detectInPage(html))
        val htmlAttr = """<html><body><section data-paywall="true">Text</section></body></html>"""
        assertEquals(Signal.PAGE_HTML_MARKER, PaywallDetector.detectInPage(htmlAttr))
    }

    @Test
    fun `page text with paywall wording is detected`() {
        val html = """<html><body><p>Dieser Artikel ist exklusiv für Abonnenten lesbar.</p></body></html>"""
        assertEquals(Signal.PAGE_TEXT_MARKER, PaywallDetector.detectInPage(html))
    }

    @Test
    fun `page with only a subscribe button in the header is not flagged`() {
        val html = """<html><body><header><button>Jetzt abonnieren</button></header>
            <article><p>Ein ganz normaler Artikeltext.</p></article>
            <footer><a href="/abo">Jetzt Abonnent werden</a></footer></body></html>"""
        assertNull(PaywallDetector.detectInPage(html))
    }

    @Test
    fun `free page html is not flagged`() {
        val html = """<html><head><title>Artikel</title></head><body><article><p>Text</p></article></body></html>"""
        assertNull(PaywallDetector.detectInPage(html))
    }

    @Test
    fun `empty page html is not flagged`() {
        assertNull(PaywallDetector.detectInPage(null))
        assertNull(PaywallDetector.detectInPage(""))
    }
}
