package de.hippokratius.myfeed.core.reading

import de.hippokratius.myfeed.core.rss.HtmlText

/**
 * Bereinigt Feed-Inhalte für die Leseansicht: kürzt typische Promo-Anhänge
 * vieler RSS-Feeds („Zum Beitrag: …“ samt Affiliate-, Social- und
 * Newsletter-Kästen) und entfernt Boilerplate-Blöcke. So bleibt nur der
 * Artikelteaser bzw. Artikeltext übrig – und die Teaser-Erkennung der
 * Leseansicht misst die wahre Textlänge statt aufgeblähter Werbetexte.
 *
 * Reine JVM-Logik, idempotent und lokal testbar.
 */
object FeedContentCleaner {

    /** Weniger als so viele Zeichen Klartext → Original behalten statt zu leeren. */
    private const val MIN_KEEP_CHARS = 40

    /**
     * Liefert das bereinigte HTML oder das Original, wenn die Bereinigung zu
     * wenig übrig ließe (z. B. ein Feed-Eintrag, der nur aus einem Bild besteht).
     */
    fun clean(html: String?): String? {
        if (html.isNullOrBlank()) return html
        val withoutNoise = HtmlBoilerplate.stripNoise(html)
        val cut = HtmlBoilerplate.cutFeedTrailer(withoutNoise)
        val stripped = HtmlBoilerplate.strip(cut).trim()
        return if (HtmlText.clean(stripped).length < MIN_KEEP_CHARS) html else stripped
    }
}
