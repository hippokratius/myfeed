package de.hippokratius.myfeed.core.reading

/**
 * Leichtgewichtige Volltext-Extraktion für die Leseansicht („Readability-lite“).
 *
 * Bewusst ohne HTML-Parser-Bibliothek: entfernt Navigations-/Werbe-Blöcke,
 * bevorzugt den längsten `<article>`- bzw. Content-`<div>`-Block und liefert
 * das verbleibende HTML-Fragment. Kein Ersatz für Mozilla Readability, aber
 * für viele Artikel-Seiten gut genug – und reine JVM-Logik, lokal testbar.
 */
object ArticleExtractor {

    /** Mindestlänge (ohne Tags) für ein akzeptables Extraktionsergebnis. */
    private const val MIN_TEXT_CHARS = 200

    private val COMMENT_REGEX = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL))
    private val BLOCK_REMOVE_REGEX = Regex(
        "<(script|style|noscript|nav|header|footer|aside|form|iframe|svg|canvas|template)[^>]*>.*?</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val ARTICLE_REGEX = Regex(
        "<article[^>]*>(.*?)</article>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val CONTENT_DIV_REGEX = Regex(
        "<div[^>]*class\\s*=\\s*[\"'][^\"']*(?:article|post|entry|content|story|body)[^\"']*[\"'][^>]*>(.*?)</div>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val TAG_REGEX = Regex("<[^>]*>")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val EMPTY_PARAGRAPH_REGEX = Regex("<p(?:\\s[^>]*)?>\\s*</p>", RegexOption.IGNORE_CASE)

    /**
     * Extrahiert den Hauptinhalt aus einer Artikel-HTML-Seite. Liefert null bei
     * leerer Eingabe oder wenn nach der Bereinigung zu wenig Text übrig ist.
     */
    fun extract(html: String?): String? {
        if (html.isNullOrBlank()) return null

        var cleaned = COMMENT_REGEX.replace(html, "")
        cleaned = BLOCK_REMOVE_REGEX.replace(cleaned, " ")

        val candidates = mutableListOf<String>()
        ARTICLE_REGEX.findAll(cleaned).forEach { candidates += it.groupValues[1] }
        if (candidates.isEmpty()) {
            CONTENT_DIV_REGEX.findAll(cleaned).forEach { candidates += it.groupValues[1] }
        }
        // Explizite Kandidaten schlagen den rohen Body immer – sonst gewinnt
        // der Seitenrahmen oft nur wegen seiner Länge.
        val best = if (candidates.isNotEmpty()) {
            candidates.maxByOrNull { textLength(it) }
        } else {
            cleaned
        } ?: return null
        val fragment = cleanFragment(best)
        return fragment.takeIf { textLength(it) >= MIN_TEXT_CHARS }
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
