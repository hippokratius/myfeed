package de.hippokratius.myfeed.core.reading

import de.hippokratius.myfeed.core.rss.HtmlText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedContentCleanerTest {

    private val teaser = "Park + Ride (P+R) kann eine schöne Möglichkeit sein, um private und öffentliche " +
        "Verkehrsmittel zu kombinieren. Etwa fahrt ihr vom Dorf an den Stadtrand, parkt das Auto und " +
        "vermeidet den stressigen Stadtverkehr, indem ihr mit der U-Bahn weiterpendelt. Der ADAC hat sich " +
        "72 Anlagen angesehen."

    /** Caschys-Blog-Feed: Teaser + „Zum Beitrag“ + Affiliate-, Social- und Google-Boxen. */
    private fun caschysDescription(): String = """
        <div><img width="720" height="431" src="https://example.org/bild.webp" alt="Park + Ride" /></div>$teaser
        <hr />
        <p><strong>Zum Beitrag:</strong> <a href="https://example.org/artikel/">Park + Ride: Im Test fällt ein Drittel der Anlagen durch</a></p>
        <p style="background-color: #fff8e6;"><strong>Dir gefällt, was wir machen?</strong> Dann hilft uns ein Einkauf über unseren Amazon-Link. Für dich wird nichts teurer, wir erhalten eine kleine Provision und können damit den Blog finanzieren.<br /><a href="https://link.amazon/xyz">Amazon.de öffnen und wie gewohnt einkaufen →</a></p>
        <p><strong>Wo du uns folgen kannst:</strong> <a href="#">Facebook</a> · <a href="#">Reddit</a> · <a href="#">Google News</a> · <a href="#">X</a> · <a href="#">Threads</a> · <a href="#">WhatsApp</a> · <a href="#">Bluesky</a></p>
        <p style="background-color: #eef3f8;"><strong>Auf dem Laufenden bleiben?</strong> Füge uns bei Google als bevorzugte Quelle hinzu, dann siehst du unsere Beiträge in den Top Stories häufiger.<br /><a href="#">Bei Google hinzufügen →</a></p>
    """.trimIndent()

    @Test
    fun `cuts the caschys feed trailer down to the teaser`() {
        val cleaned = assertNotNull(FeedContentCleaner.clean(caschysDescription()))
        val text = HtmlText.clean(cleaned)

        assertTrue(text.startsWith("Park + Ride (P+R)"))
        assertTrue(text.endsWith("72 Anlagen angesehen."))
        assertFalse(text.contains("Zum Beitrag"))
        assertFalse(text.contains("Amazon"))
        assertFalse(text.contains("folgen kannst"))
        assertFalse(text.contains("Google"))
        assertFalse(text.contains("<hr"))
        // Vorher: 717 Zeichen (über der Teaser-Grenze von 600) – jetzt echte Teaser-Länge.
        assertTrue(text.length < 600, "Teaser bleibt zu lang: ${text.length}")
        // Das Bild bleibt erhalten.
        assertTrue(cleaned.contains("<img"))
    }

    @Test
    fun `cuts the wordpress-com trailer`() {
        val html = "<p>$teaser</p>\n<p>The post <a href=\"#\">Park + Ride im Test</a> appeared first on <a href=\"#\">Beispielblog</a>.</p>"
        val text = HtmlText.clean(FeedContentCleaner.clean(html))
        assertTrue(text.startsWith("Park + Ride (P+R)"))
        assertFalse(text.contains("appeared first on"))
    }

    @Test
    fun `cuts the german appeared-first trailer`() {
        val html = "<p>$teaser</p>\n<p>Der Beitrag <a href=\"#\">Park + Ride im Test</a> erschien zuerst auf <a href=\"#\">Beispielblog</a>.</p>"
        val text = HtmlText.clean(FeedContentCleaner.clean(html))
        assertTrue(text.startsWith("Park + Ride (P+R)"))
        assertFalse(text.contains("erschien zuerst"))
    }

    @Test
    fun `removes boilderplate blocks from feed content`() {
        val html = "<p>$teaser</p>" +
            "<div class=\"sharedaddy\"><h3>Teilen:</h3><a>X</a></div>" +
            "<p class=\"post-tags\">Tags: <a>Mobilität</a></p>"
        val text = HtmlText.clean(FeedContentCleaner.clean(html))
        assertTrue(text.contains("Park + Ride (P+R)"))
        assertFalse(text.contains("Teilen:"))
        assertFalse(text.contains("Tags:"))
    }

    @Test
    fun `clean teaser stays untouched`() {
        val html = "<p>$teaser</p><p>Zweiter Absatz mit Details.</p>"
        assertEquals(html, FeedContentCleaner.clean(html))
    }

    @Test
    fun `keeps original when cleaning would leave almost nothing`() {
        val html = "<p><strong>Zum Beitrag:</strong> <a href=\"#\">Nur ein Link</a></p>"
        assertEquals(html, FeedContentCleaner.clean(html))
    }

    @Test
    fun `handles null and blank input`() {
        assertNull(FeedContentCleaner.clean(null))
        assertEquals("   ", FeedContentCleaner.clean("   "))
    }
}
