package de.hippokratius.myfeed.core.reading

import de.hippokratius.myfeed.core.rss.HtmlText

/**
 * Entfernt typische Boilerplate-Blöcke aus Artikel-HTML: Werbe-/Affiliate-
 * Kästen, Teilen- und Lesezeichen-Leisten, Autoren-, Meta- und Tag-Zeilen,
 * Kommentarbereiche, „verwandte Artikel“ und Newsletter-Kästen.
 *
 * Regex-basiert, aber mit balanciertem Tag-Scanner, damit verschachtelte
 * `<div>`-Baukästen vollständig entfernt werden. Reine JVM-Logik, lokal testbar.
 */
internal object HtmlBoilerplate {

    /** Ein Element-Block: Attribute des öffnenden Tags + inneres HTML. */
    data class Block(val attrs: String, val inner: String)

    private val COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val NOISE_BLOCK_REGEX = Regex(
        """<(script|style|noscript|nav|header|footer|aside|form|iframe|svg|canvas|template)[^>]*>.*?</\1>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val OPEN_TAG_REGEX = Regex("""<([a-zA-Z][a-zA-Z0-9]*)\b([^>]*)>""")
    private val CLASS_ATTR_REGEX = Regex("""(?:^|\s)(?:class|id)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val HIDDEN_STYLE_REGEX = Regex("""(?:display\s*:\s*none|visibility\s*:\s*hidden)""", RegexOption.IGNORE_CASE)
    private val HIDDEN_ATTR_REGEX = Regex("""(?:^|\s)(?:hidden(?:\s|=|$)|aria-hidden\s*=\s*["']true["'])""", RegexOption.IGNORE_CASE)

    /** Elemente, die als Boilerplate entfernt werden dürfen. */
    private val REMOVABLE_TAGS = setOf(
        "div", "section", "aside", "header", "footer", "p", "figure", "ul", "ol", "span", "nav", "form", "table",
    )

    /**
     * Klassennamen-Wörter (an „-“/„_“ zerlegt), die immer auf Boilerplate
     * hindeuten: Anzeigen, Affiliate, Teilen, Tags, Autoren-Meta, Kommentare.
     */
    private val STRONG_WORDS = setOf(
        "aawp", "affiliate", "affiliates", "advert", "advertisement", "advertising",
        "ad", "ads", "adbox", "adslot", "adsbygoogle", "sponsor", "sponsored",
        "promo", "promotion", "newsletter",
        "share", "sharing", "sharedaddy", "social", "socials", "bookmark", "bookmarks",
        "related", "relatedposts", "tags", "tag", "tagcloud", "topics", "category", "categories",
        "byline", "meta", "author", "bio", "rating", "ratings", "actions",
        "comments", "comment", "respond", "commentlist", "hidden",
    )

    /** Ganze Klassennamen-Fragmente, die auf Boilerplate hindeuten (z. B. „internal-link“). */
    private val STRONG_FRAGMENTS = listOf(
        "internal-link", "read-more", "readmore", "more-link", "related-links",
        "article-topics", "post-actions", "post-sharing",
    )

    /**
     * Rahmen-/Layout-Begriffe: nur entfernen, solange der Block kleiner als die
     * Hälfte des Textes ist – ein Seiten-Wrapper („content-sidebar-wrap“) darf
     * nicht den Artikel selbst mitnehmen.
     */
    private val LAYOUT_WORDS = setOf(
        "sidebar", "widget", "widgets", "menu", "nav", "navbar", "navigation",
        "breadcrumb", "breadcrumbs", "pagination", "pager",
    )

    /** Klassen, die nur für Screenreader oder zum Verstecken gedacht sind. */
    private val SPECIAL_CLASS_NAMES = listOf("sr-only", "visually-hidden", "screen-reader-text", "visuallyhidden")

    /** Tag-/Kategorie-Zeile am Artikelende („Tags: Digitalstaat“). */
    private const val TRAILER_TEXT_MAX = 300
    private val TRAILER_TEXT_REGEX = Regex(
        """^\s*(?:tags?|schlagw(?:ö|oe)rter|stichworte?|kategorien|filed under|categories|topics)\s*:""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Startmarken typischer Feed-Promo-Anhänge. „Zum Beitrag: …“ hängen viele
     * WordPress-Feeds an; danach folgen meist Affiliate-, Social- und
     * Newsletter-Kästen, die mitgekürzt werden.
     */
    private val FEED_TRAILER_MARKERS = listOf(
        Regex("""<p[^>]*>\s*<strong>\s*Zum Beitrag\b""", RegexOption.IGNORE_CASE),
        Regex("""<p[^>]*>\s*Zum Beitrag\b[^<]{0,20}:?\s*<a\b""", RegexOption.IGNORE_CASE),
        Regex("""<(?:strong|b)>\s*Zum Beitrag\s*:?\s*</(?:strong|b)>""", RegexOption.IGNORE_CASE),
        // WordPress.com/Plugins: „The post <a>Titel</a> appeared first on <a>Blog</a>.“
        Regex("""<p[^>]*>\s*The post\s+<a\b""", RegexOption.IGNORE_CASE),
        Regex("""<p[^>]*>\s*The post\b[^<]{0,80}appeared first on\b""", RegexOption.IGNORE_CASE),
        // Deutsch: „Der Beitrag <a>Titel</a> erschien zuerst auf <a>Blog</a>.“
        Regex("""<p[^>]*>\s*(?:Der Beitrag|Der Artikel|Dieser Beitrag)\s+<a\b""", RegexOption.IGNORE_CASE),
        Regex(
            """<p[^>]*>\s*(?:Der Beitrag|Der Artikel|Dieser Beitrag)\b[^<]{0,80}erschien zuerst\b""",
            RegexOption.IGNORE_CASE,
        ),
    )
    private val TRAILING_HR_REGEX = Regex("""(?:\s*<hr\b[^>]*>\s*)+$""", RegexOption.IGNORE_CASE)

    /** Entfernt Kommentare sowie Skript-, Navigations- und Fußzeilen-Blöcke. */
    fun stripNoise(html: String): String = NOISE_BLOCK_REGEX.replace(COMMENT_REGEX.replace(html, " "), " ")

    /** Kürzt typische Feed-Promo-Anhänge ab (siehe [FEED_TRAILER_MARKERS]). */
    fun cutFeedTrailer(html: String): String {
        var cut = -1
        for (marker in FEED_TRAILER_MARKERS) {
            val match = marker.find(html) ?: continue
            if (cut < 0 || match.range.first < cut) cut = match.range.first
        }
        if (cut < 0) return html
        return TRAILING_HR_REGEX.replace(html.substring(0, cut), "").trimEnd()
    }

    /**
     * Entfernt Boilerplate-Blöcke aus einem Artikel-Fragment und gibt das
     * bereinigte HTML zurück.
     */
    fun strip(html: String): String {
        if (html.isEmpty()) return html
        val totalTextLen = HtmlText.clean(html).length
        var result = html
        var searchFrom = 0
        while (searchFrom < result.length) {
            val match = OPEN_TAG_REGEX.find(result, searchFrom) ?: break
            val tag = match.groupValues[1].lowercase()
            val attrs = match.groupValues[2]
            if (tag !in REMOVABLE_TAGS || attrs.trimEnd().endsWith("/")) {
                searchFrom = match.range.last + 1
                continue
            }
            val close = findClose(result, match.range.first, tag)
            if (close == null) {
                searchFrom = match.range.last + 1
                continue
            }
            val inner = result.substring(match.range.last + 1, close.first)
            val innerTextLen = HtmlText.clean(inner).length
            val remove = isHidden(attrs) ||
                isBoilerplateAttrs(attrs, innerTextLen, totalTextLen) ||
                isTrailerText(innerTextLen, inner)
            if (remove) {
                result = result.substring(0, match.range.first) + " " + result.substring(close.second)
                searchFrom = match.range.first
            } else {
                searchFrom = match.range.last + 1
            }
        }
        return result
    }

    /**
     * Liefert die inneren HTML-Blöcke aller Elemente des Tags – auch
     * verschachtelte. [predicate] entscheidet anhand der Attribute des
     * öffnenden Tags, ob ein Block aufgenommen wird.
     */
    fun blocks(html: String, tag: String, predicate: (String) -> Boolean = { true }): List<Block> {
        val wanted = tag.lowercase()
        val result = mutableListOf<Block>()
        var searchFrom = 0
        while (searchFrom < html.length) {
            val match = OPEN_TAG_REGEX.find(html, searchFrom) ?: break
            val attrs = match.groupValues[2]
            val selfClosing = attrs.trimEnd().endsWith("/")
            if (match.groupValues[1].lowercase() != wanted || selfClosing) {
                searchFrom = match.range.last + 1
                continue
            }
            if (predicate(attrs)) {
                val close = findClose(html, match.range.first, wanted)
                if (close != null) {
                    result += Block(attrs, html.substring(match.range.last + 1, close.first))
                }
            }
            // Innerhalb weiterzuscannen findet auch verschachtelte Blöcke (z. B. entry-inner in entry).
            searchFrom = match.range.last + 1
        }
        return result
    }

    private fun isHidden(attrs: String): Boolean =
        HIDDEN_STYLE_REGEX.containsMatchIn(attrs) || HIDDEN_ATTR_REGEX.containsMatchIn(attrs)

    private fun isBoilerplateAttrs(attrs: String, innerTextLen: Int, totalTextLen: Int): Boolean {
        for (match in CLASS_ATTR_REGEX.findAll(attrs)) {
            for (token in match.groupValues[1].split(' ', '\t', '\n', '\r')) {
                if (token.isEmpty()) continue
                if (isStrongToken(token)) return true
                if (isLayoutToken(token) && innerTextLen * 2 < totalTextLen) return true
            }
        }
        return false
    }

    private fun isStrongToken(raw: String): Boolean {
        val token = raw.lowercase()
        if (SPECIAL_CLASS_NAMES.any { token == it || token.startsWith("$it-") }) return true
        if (STRONG_FRAGMENTS.any { token.contains(it) }) return true
        return segments(token).any { it in STRONG_WORDS }
    }

    private fun isLayoutToken(raw: String): Boolean =
        segments(raw.lowercase()).any { it in LAYOUT_WORDS }

    private fun segments(token: String): List<String> =
        token.split('-', '_').filter { it.isNotEmpty() }

    private fun isTrailerText(innerTextLen: Int, inner: String): Boolean {
        if (innerTextLen == 0 || innerTextLen > TRAILER_TEXT_MAX) return false
        return TRAILER_TEXT_REGEX.containsMatchIn(HtmlText.clean(inner))
    }

    /**
     * Findet zum öffnenden Tag ab [openStart] das passende Schluss-Tag unter
     * Zählung gleichnamiger verschachtelter Tags. Liefert (Start des
     * Schluss-Tags, Index direkt dahinter) oder null bei unbalanciertem HTML.
     */
    private fun findClose(html: String, openStart: Int, tag: String): Pair<Int, Int>? {
        val openEnd = html.indexOf('>', openStart)
        if (openEnd < 0) return null
        if (html[openEnd - 1] == '/') return null
        var depth = 1
        var cursor = openEnd + 1
        while (cursor < html.length) {
            val lt = html.indexOf('<', cursor)
            if (lt < 0) return null
            if (html.startsWith("<!--", lt)) {
                val commentEnd = html.indexOf("-->", lt)
                cursor = if (commentEnd < 0) html.length else commentEnd + 3
                continue
            }
            val gt = html.indexOf('>', lt)
            if (gt < 0) return null
            if (lt + 1 < html.length && (html[lt + 1] == '/' || html[lt + 1].isLetter())) {
                if (tagName(html, lt, gt) == tag) {
                    val isClosing = html[lt + 1] == '/'
                    val isSelfClosing = html.substring(lt, gt).trimEnd().endsWith("/")
                    if (isClosing) {
                        depth--
                        if (depth == 0) return lt to (gt + 1)
                    } else if (!isSelfClosing) {
                        depth++
                    }
                }
            }
            cursor = gt + 1
        }
        return null
    }

    /** Tag-Name ab dem öffnenden `<` bis zum Namenende (Buchstaben/Ziffern). */
    private fun tagName(html: String, lt: Int, gt: Int): String {
        var start = lt + 1
        if (start < gt && html[start] == '/') start++
        var end = start
        while (end < gt && (html[end].isLetterOrDigit())) end++
        return html.substring(start, end).lowercase()
    }
}
