package de.hippokratius.myfeed.core.reading

/**
 * Leichtgewichtige Volltext-Extraktion für die Leseansicht („Readability-lite“).
 *
 * Bewusst ohne HTML-Parser-Bibliothek: entfernt Navigations-/Werbe-Blöcke,
 * bevorzugt einen präzisen Content-Block (`entry-inner`, `post-content`, …)
 * vor dem ganzen `<article>` und entfernt danach Boilerplate wie Affiliate-
 * Kästen, Teilen-Leisten, Autoren-Bio, Tags und Kommentar-Bereiche. Kein
 * Ersatz für Mozilla Readability, aber für viele Artikel-Seiten gut genug –
 * und reine JVM-Logik, lokal testbar.
 */
object ArticleExtractor {

    /** Mindestlänge (ohne Tags) für ein akzeptables Extraktionsergebnis. */
    private const val MIN_TEXT_CHARS = 200

    private val TAG_REGEX = Regex("<[^>]*>")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val EMPTY_PARAGRAPH_REGEX = Regex("<p(?:\\s[^>]*)?>\\s*</p>", RegexOption.IGNORE_CASE)
    private val CLASS_ATTR_REGEX = Regex("""(?:^|\s)class\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)

    /**
     * Klassennamen, die den Artikelkörper klar bezeichnen. Ein solcher Block
     * schlägt das ganze `<article>`, wenn er den Großteil des Textes enthält –
     * so fallen Byline, Kategorie, Titelzeile, Tags und Boxen am Rand weg.
     */
    private val STRONG_CONTENT_CLASSES = setOf(
        "entry-inner", "entry-content", "post-content", "post-entry", "post-body",
        "article-content", "article-body", "article-inner",
        "story-body", "story-content", "content-body",
        "single-content", "td-post-content",
    )

    /** Lockere Content-Klassen – nur Fallback, wenn weder Artikel noch starker Block da sind. */
    private val GENERIC_CONTENT_WORDS = setOf("article", "content", "entry", "story", "body")

    /**
     * Extrahiert den Hauptinhalt aus einer Artikel-HTML-Seite. Liefert null bei
     * leerer Eingabe oder wenn nach der Bereinigung zu wenig Text übrig ist.
     */
    fun extract(html: String?): String? {
        if (html.isNullOrBlank()) return null

        val cleaned = HtmlBoilerplate.stripNoise(html)

        val articleBlocks = HtmlBoilerplate.blocks(cleaned, "article")
            .map { HtmlBoilerplate.strip(it.inner) }
        val strongBlocks = HtmlBoilerplate.blocks(cleaned, "div") { hasStrongContentClass(it) }
            .map { HtmlBoilerplate.strip(it.inner) }
        val genericBlocks = HtmlBoilerplate.blocks(cleaned, "div") { hasGenericContentClass(it) }
            .map { HtmlBoilerplate.strip(it.inner) }

        val bestArticle = articleBlocks.maxByOrNull { textLength(it) }
        val bestStrong = strongBlocks.maxByOrNull { textLength(it) }
        val bestGeneric = genericBlocks.maxByOrNull { textLength(it) }

        val strongLen = bestStrong?.let { textLength(it) } ?: 0
        val articleLen = bestArticle?.let { textLength(it) } ?: 0

        val chosen = when {
            // Ein präziser Content-Block (z. B. „entry-inner“) gewinnt, sobald er
            // mindestens die Hälfte des Artikeltexts ausmacht.
            bestStrong != null && strongLen >= MIN_TEXT_CHARS && strongLen * 2 >= articleLen -> bestStrong
            bestArticle != null -> bestArticle
            bestStrong != null -> bestStrong
            bestGeneric != null -> bestGeneric
            else -> HtmlBoilerplate.strip(cleaned)
        }
        val fragment = cleanFragment(chosen)
        return fragment.takeIf { textLength(it) >= MIN_TEXT_CHARS }
    }

    private fun hasStrongContentClass(attrs: String): Boolean =
        classValues(attrs).any { raw ->
            val token = raw.lowercase().replace('_', '-').replace("--", "-")
            token in STRONG_CONTENT_CLASSES
        }

    private fun hasGenericContentClass(attrs: String): Boolean =
        classValues(attrs).any { raw ->
            raw.lowercase().split('-', '_').any { it in GENERIC_CONTENT_WORDS }
        }

    private fun classValues(attrs: String): List<String> {
        val values = mutableListOf<String>()
        for (match in CLASS_ATTR_REGEX.findAll(attrs)) {
            values += match.groupValues[1].split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        }
        return values
    }

    /** Textlänge ohne HTML-Tags – Bewertungsmaß für die Kandidatenwahl. */
    private fun textLength(html: String): Int = TAG_REGEX.replace(html, "").length

    /** Entfernt leere Absätze und normalisiert Whitespace, behält Tags aber bei. */
    private fun cleanFragment(fragment: String): String {
        var result = EMPTY_PARAGRAPH_REGEX.replace(fragment, "")
        result = result.replace(WHITESPACE_REGEX, " ").trim()
        return result
    }
}
