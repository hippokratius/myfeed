package de.hippokratius.myfeed.core.model

/** Ein einzelner Eintrag aus einem RSS-/Atom-Feed. */
data class RssItem(
    val title: String,
    val link: String,
    val guid: String,
    val imageUrl: String? = null,
    /** Veröffentlichungszeitpunkt in Epoch-Millis, null wenn nicht parsebar. */
    val publishedAtMillis: Long? = null,
    /**
     * Roher HTML-Inhalt (RSS description/content:encoded, Atom content/summary) –
     * Grundlage der Leseansicht. Null, wenn der Feed keinen Inhalt liefert.
     */
    val descriptionHtml: String? = null,
)

/** Ergebnis des Parsens eines Feeds. */
data class ParsedFeed(
    val title: String?,
    val items: List<RssItem>,
    /** Vom Feed deklariertes Logo (RSS channel/image, Atom icon/logo). */
    val iconUrl: String? = null,
)

/** Ein Feed-Eintrag aus einer OPML-Datei. */
data class OpmlFeed(
    val title: String?,
    val xmlUrl: String,
    /** Name des umschließenden OPML-Ordners (innerster gewinnt), null ohne Ordner. */
    val category: String? = null,
)
