package de.hippokratius.myfeed.core.paywall

import de.hippokratius.myfeed.core.rss.HtmlText

/**
 * Heuristische Paywall-Erkennung für Artikel.
 *
 * Zwei Quellen:
 *  - Feed-Daten (Titel, URL, Feed-Beschreibung) – liegen beim Sync vor, kosten
 *    keinen Netzwerkzugriff und werden sofort beim Einlesen bewertet.
 *  - Artikel-Seite (HTML) – wird erst beim Volltext-Nachladen der Leseansicht
 *    geprüft und kann das Verdikt nachträglich auf „vermutlich Paywall“ setzen.
 *
 * Bewusst konservativ: lieber einen Abo-Artikel übersehen als freie Artikel
 * fälschlich mit einem Abo-Abzeichen versehen. Reine JVM-Logik, lokal testbar.
 */
object PaywallDetector {

    /** Beleg, der zum Verdikt „vermutlich Paywall“ geführt hat. */
    enum class Signal {
        /** Titel trägt ein Abo-/Plus-Kürzel, z. B. „SPIEGEL+ …“ oder „… (Abo)“. */
        TITLE_MARKER,

        /** URL verweist auf einen Bezahlinhalts-Pfad („/plus/…“, „/premium/…“). */
        URL_MARKER,

        /** Kurze Feed-Beschreibung enthält einen Abo-Hinweis („nur für Abonnenten“). */
        CONTENT_MARKER,

        /** Seiten-Meta: `article:content_tier` = locked. */
        PAGE_META,

        /** Strukturierte Daten: schema.org `isAccessibleForFree` = false. */
        PAGE_JSON_LD,

        /** Seiten-HTML: Paywall-Klassen/-Attribute („paywall“, „paid-content“). */
        PAGE_HTML_MARKER,

        /** Seitentext enthält einen Abo-Hinweis („Weiterlesen mit Abo“). */
        PAGE_TEXT_MARKER,
    }

    /** Feed-Beschreibungen bis zu dieser Länge gelten als Teaser (analog Leseansicht). */
    private const val CONTENT_TEASER_LIMIT = 600

    /**
     * Marken-Kürzel deutschsprachiger Abo-Angebote im Titel. Nur am Wortanfang,
     * damit „Umwelt+“ nicht auf „WELT+“ trifft.
     */
    private val TITLE_BRAND_MARKERS = Regex(
        """(?<![A-Za-zÄÖÜäöüß])(?:spiegel\+|zeit\+|faz\+|heise\+|weltplus|welt\+|sz plus|sz\+""" +
            """|nzz\+|presse\+|kurier\+|standard plus|t3n pro|handelsblatt\+|wiwo\+|manager\+|brand eins\+)""",
        RegexOption.IGNORE_CASE,
    )

    /** Generisches Marken-Kürzel am Titelanfang: „MARKEN+ Titel“ bzw. „marke+ | Titel“. */
    private val TITLE_BRAND_PREFIX = Regex("""^[^\s+]{2,20}\+\s*(?:[|:–—-]\s*)?[A-ZÄÖÜ]""")

    /** Abo-Kennzeichnung in Klammern oder als Suffix: „Titel (Abo)“, „Titel | +“, „Artikel – Premium“. */
    private val TITLE_SUFFIX_MARKERS = Regex(
        """(?:[\[(]\s*(?:\+|plus|abo|abonnement|paywall|premium|bezahlinhalt)\s*[\])]""" +
            """|\|\s*(?:\+|abo|abonnement|paywall|premium)\s*$""" +
            """|(?:–|—|-)\s*(?:abo|paywall|premium)\s*$)""",
        RegexOption.IGNORE_CASE,
    )

    /** Pfadsegmente, die auf Bezahlinhalte hindeuten („/plus/…“, „/premium/…“). */
    private val URL_PATH_MARKERS = Regex(
        """/(?:plus|premium|abo|abonnement|paywall|bezahlinhalt\w*)/""",
        RegexOption.IGNORE_CASE,
    )

    private val URL_QUERY_MARKERS = Regex("""[?&](?:paywall|premium|abo)=1\b""", RegexOption.IGNORE_CASE)

    /**
     * Abo-Hinweise in einer kurzen Feed-Beschreibung. Bewusst ohne Phrasen wie
     * „Jetzt abonnieren“ – die stehen in Feeds oft für Newsletter-Werbung.
     */
    private val CONTENT_MARKERS = Regex(
        listOf(
            """nur für abonnent""",
            """nur abonnenten""",
            """nur mit abo\b""",
            """abo abschließen""",
            """abonnement erforderlich""",
            """exklusiv für abonnent""",
            """weiterlesen mit\b[^.]{0,30}\b(?:abo|plus|premium|ticket)\b""",
            """bezahlschranke""",
            """subscribe to (?:continue|read|keep reading)""",
            """to continue reading""",
            """for subscribers only""",
            """subscribers only""",
            """already a subscriber""",
            """reached your (?:free )?article limit""",
            """metered content""",
        ).joinToString("|"),
        RegexOption.IGNORE_CASE,
    )

    private val META_TAG_REGEX = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val CONTENT_ATTR_REGEX = Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val JSON_LD_PAID = Regex(
        """["']isAccessibleForFree["']\s*:\s*(?:false|["']false["'])""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_PAYWALL_MARKERS = Regex(
        """(?:data-paywall\b|(?:class|id)\s*=\s*["'][^"']*(?:\bpaywall\b|paywall-active\b|is-paywalled\b|\bpaid-content\b|\bpremium-content\b)[^"']*["'])""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Abo-Hinweise auf der Artikelseite. Nur Formulierungen, die in Kopf- oder
     * Fußzeilen nicht vorkommen – „Jetzt abonnieren“ steht als Werbe-Button
     * auf fast jeder Zeitungsseite.
     */
    private val PAGE_TEXT_MARKERS = Regex(
        listOf(
            """dieser artikel ist (?:nur |exklusiv )?für abonnent""",
            """dieser artikel ist (?:nur )?mit (?:abo|abonnement|plus)""",
            """nur für abonnentinnen und abonnenten""",
            """weiterlesen mit\b[^.]{0,30}\b(?:abo|plus|premium|ticket)\b""",
            """sie haben ihr (?:gratis-?)?lesekontingent""",
            """subscribe to continue""",
            """to continue reading,? (?:please )?subscribe""",
            """this article is for subscribers""",
            """already a subscriber\?""",
            """sign in to (?:continue|keep) reading""",
            """(?:you have )?reached your (?:free )?article limit""",
            """\d+ (?:free )?articles? remaining""",
        ).joinToString("|"),
        RegexOption.IGNORE_CASE,
    )

    /**
     * Bewertet einen Feed-Eintrag: Titel, URL und (optionale) Feed-Beschreibung.
     * Liefert das erste zutreffende Signal oder null, wenn nichts für eine
     * Paywall spricht.
     */
    fun detect(title: String, link: String, contentHtml: String?): Signal? {
        titleSignal(title)?.let { return it }
        urlSignal(link)?.let { return it }
        if (!contentHtml.isNullOrBlank()) {
            val text = HtmlText.clean(contentHtml)
            // Nur kurze Teaser prüfen: Liefert der Feed den ganzen Artikel,
            // ist er offensichtlich frei lesbar – ein erwähnter Abo-Begriff im
            // Fließtext (z. B. über Streaming-Dienste) wäre sonst ein Fehlalarm.
            if (text.length <= CONTENT_TEASER_LIMIT && CONTENT_MARKERS.containsMatchIn(text)) {
                return Signal.CONTENT_MARKER
            }
        }
        return null
    }

    /** Bequemlichkeit für Aufrufer, die nur ein Ja/Nein brauchen. */
    fun isLikelyPaywalled(title: String, link: String, contentHtml: String?): Boolean =
        detect(title, link, contentHtml) != null

    /**
     * Prüft die geladene Artikel-Seite. Verlässlich sind vor allem strukturierte
     * Angaben (`article:content_tier`, schema.org `isAccessibleForFree`); Text-
     * und Klassen-Marker sind die schwächeren Ergänzungen.
     */
    fun detectInPage(html: String?): Signal? {
        if (html.isNullOrBlank()) return null

        // Explizit als frei deklarierte Seiten nicht als Paywall werten: Die
        // content_tier-Meta ist die verlässlichste Gegenprobe.
        for (tag in META_TAG_REGEX.findAll(html)) {
            val value = tag.value
            if (!value.contains("content_tier", ignoreCase = true)) continue
            when (CONTENT_ATTR_REGEX.find(value)?.groupValues?.get(1)?.trim()?.lowercase()) {
                "locked" -> return Signal.PAGE_META
                "free" -> return null
            }
        }
        if (JSON_LD_PAID.containsMatchIn(html)) return Signal.PAGE_JSON_LD
        if (HTML_PAYWALL_MARKERS.containsMatchIn(html)) return Signal.PAGE_HTML_MARKER
        if (PAGE_TEXT_MARKERS.containsMatchIn(HtmlText.clean(html))) return Signal.PAGE_TEXT_MARKER
        return null
    }

    private fun titleSignal(title: String): Signal? {
        if (title.isBlank()) return null
        val markers = listOf(TITLE_BRAND_MARKERS, TITLE_BRAND_PREFIX, TITLE_SUFFIX_MARKERS)
        return if (markers.any { it.containsMatchIn(title) }) Signal.TITLE_MARKER else null
    }

    private fun urlSignal(link: String): Signal? {
        if (link.isBlank()) return null
        return if (URL_PATH_MARKERS.containsMatchIn(link) || URL_QUERY_MARKERS.containsMatchIn(link)) {
            Signal.URL_MARKER
        } else {
            null
        }
    }
}
