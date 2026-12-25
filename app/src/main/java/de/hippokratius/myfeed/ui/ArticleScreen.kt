package de.hippokratius.myfeed.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import de.hippokratius.myfeed.AppGraph
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.core.rss.HtmlText
import de.hippokratius.myfeed.data.ArticleEntity
import de.hippokratius.myfeed.settings.AppSettings
import de.hippokratius.myfeed.settings.ReaderTheme
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Escaped HTML-Sonderzeichen, bevor der Titel ins Lese-Dokument wandert. */
private fun escapeHtml(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Ab so viel Plaintext gilt der Feed-Inhalt als Volltext – kein Nachladen nötig. */
private const val FULLTEXT_TEASER_LIMIT = 600

/** Mindestgewinn an Plaintext, damit ein nachgeladener Volltext den Teaser ersetzt. */
private const val FULLTEXT_MIN_GAIN = 200

/**
 * Leseansicht eines Artikels (optionaler Lesemodus). Öffnen archiviert und
 * markiert gelesen – konsistent zum Browser-Öffnen. Fehlt der Inhalt, wird für
 * lokale Artikel automatisch der Volltext vom Artikel-URL nachgeladen (Stufe 2);
 * sonst führt ein Button in den Browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleScreen(
    graph: AppGraph,
    articleId: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settingsRepository.settings.collectAsState(initial = AppSettings())
    val article by remember(articleId) { graph.articleDao.observeById(articleId) }
        .collectAsState(initial = null)
    val feed by remember(article) {
        if (article == null) flowOf(null) else graph.feedDao.observeById(article!!.feedId)
    }.collectAsState(initial = null)

    // Beim Öffnen archivieren + gelesen markieren (wie Browser-Öffnen, Q6).
    LaunchedEffect(article?.id) {
        val id = article?.id ?: return@LaunchedEffect
        graph.backendRegistry.current().markOpened(id, System.currentTimeMillis())
    }

    // Volltext-Nachladen: Der Feed-Inhalt ist oft nur ein Teaser (heise, viele
    // WordPress-Feeds) – dann wird der Volltext vom Artikel-URL nachgeladen
    // und ersetzt den Teaser, wenn er deutlich länger ist. Läuft für beide
    // Origins; JS-lastige Seiten (z. B. AlternativeTo) scheitern an der
    // Extraktion und behalten den Teaser bzw. den Browser-Hinweis.
    var fullTextFailed by remember(articleId) { mutableStateOf(false) }
    var showReaderSettings by remember { mutableStateOf(false) }
    LaunchedEffect(article?.id, article?.contentHtml) {
        val current = article ?: return@LaunchedEffect
        if (current.link.isBlank() || fullTextFailed) return@LaunchedEffect
        val existingText = HtmlText.clean(current.contentHtml)
        if (existingText.length >= FULLTEXT_TEASER_LIMIT) return@LaunchedEffect
        val result = graph.articleContentFetcher.fetchFullText(current)
        // Die geladene Seite kann das Verdikt nachträglich bestätigen. Ein
        // „Kein Abo“ des Nutzers bleibt dabei unangetastet.
        if (result.pagePaywall && current.paywall != true && !current.paywallDismissed) {
            graph.articleDao.setPaywall(current.id, true)
        }
        val full = result.html
        val extractedText = full?.let { HtmlText.clean(it) }.orEmpty()
        if (full != null && extractedText.length > existingText.length + FULLTEXT_MIN_GAIN) {
            graph.articleDao.updateContent(current.id, full)
        } else {
            fullTextFailed = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = article?.sourceTitle.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    val current = article
                    if (current != null) {
                        val readerSettingsLabel = stringResource(R.string.reader_settings)
                        IconButton(
                            onClick = { showReaderSettings = true },
                            modifier = Modifier.semantics { contentDescription = readerSettingsLabel },
                        ) {
                            Text(
                                text = "Aa",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(onClick = { openLink(context, current.link) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_open_in_browser),
                                contentDescription = stringResource(R.string.action_open_in_browser),
                            )
                        }
                        BookmarkIcon(
                            article = current,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onToggleBookmark = { toggleBookmark(graph, it) },
                        )
                        IconButton(onClick = { shareArticle(context, current) }) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = stringResource(R.string.action_share),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val current = article
        if (current == null) {
            // Artikel ist weg (Aufbewahrung/Cleanup) – kurze Notiz statt Leerfläche.
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.article_no_content),
                    style = MaterialTheme.typography.bodyLarge,
                )
                TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                SourceRow(article = current, iconPath = feed?.iconPath)
                if (current.paywall == true) {
                    PaywallReaderNotice(
                        onMarkFree = {
                            scope.launch { graph.articleDao.dismissPaywall(current.id) }
                        },
                    )
                }

                val hasContent = !current.contentHtml.isNullOrBlank()
                val showLoading = !hasContent && !fullTextFailed
                when {
                    hasContent -> ArticleWebView(
                        html = current.contentHtml!!,
                        title = current.title,
                        baseUrl = current.link,
                        settings = settings,
                        showImages = settings.showImages,
                        onOpenLink = { openLink(context, it) },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                    showLoading -> Text(
                        text = stringResource(R.string.article_loading_content),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                    else -> Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                        Text(
                            text = stringResource(R.string.article_no_content),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(onClick = { openLink(context, current.link) }) {
                            Text(stringResource(R.string.article_open_browser))
                        }
                    }
                }
            }
        }
    }

    // Google-Books-artiges Einstellungs-Overlay: Änderungen wirken sofort auf
    // den Artikeltext dahinter (bzw. auf die Lorem-ipsum-Vorschau im Panel).
    if (showReaderSettings) {
        ReaderSettingsSheet(
            settings = settings,
            showPreview = article?.contentHtml.isNullOrBlank(),
            onDismiss = { showReaderSettings = false },
            onTheme = { theme ->
                scope.launch { graph.settingsRepository.setReaderTheme(theme) }
            },
            onFontSize = { size ->
                scope.launch { graph.settingsRepository.setReaderFontSizeSp(size) }
            },
            onLineHeight = { percent ->
                scope.launch { graph.settingsRepository.setReaderLineHeightPercent(percent) }
            },
            onSerif = { enabled ->
                scope.launch { graph.settingsRepository.setReaderSerif(enabled) }
            },
        )
    }
}

/**
 * Hinweisstreifen über dem Artikeltext: Der Artikel liegt vermutlich hinter
 * einer Bezahlschranke, der Inhalt könnte also nur ein Teaser sein. „Kein Abo“
 * verwirft das Verdikt dauerhaft.
 */
@Composable
private fun PaywallReaderNotice(onMarkFree: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.paywall_reader_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onMarkFree) {
            Text(stringResource(R.string.paywall_reader_mark_free))
        }
    }
}

/** Quellenzeile über dem Artikeltext: Favicon + Quellenname + relative Zeit. */
@Composable
private fun SourceRow(article: ArticleEntity, iconPath: String?) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconPath != null) {
            AsyncImage(
                model = File(iconPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(16.dp).clip(CircleShape),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = "${article.sourceTitle} · ${relativeTime(article)}",
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Rendert den Artikel als ruhiges Lese-Dokument: WebView ohne JavaScript, mit
 * injiziertem CSS für Theme, Schriftgröße, Zeilenabstand, Serifen, Breite und
 * Ränder. Links im Text öffnen den Browser; Bilder laufen über den WebView-Cache.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ArticleWebView(
    html: String,
    title: String,
    baseUrl: String,
    settings: AppSettings,
    showImages: Boolean,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // CSS-px sind dichteunabhängig (≈ dp): Den sp-Wert DIREKT als CSS-px
    // übernehmen – nicht mit toPx() umrechnen! Das multiplizierte mit der
    // Bildschirmdichte (17 sp → ~51 CSS-px) und machte den Text riesig.
    val fontSizeCss = settings.readerFontSizeSp
    val linkColorCss = "#%06X".format(MaterialTheme.colorScheme.primary.toArgb() and 0xFFFFFF)
    val palette = ReaderPalette.forTheme(settings.readerTheme, isSystemInDarkTheme())
    val document = remember(html, title, settings, showImages, fontSizeCss, linkColorCss, palette) {
        buildArticleDocument(html, title, fontSizeCss, linkColorCss, palette, settings, showImages)
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                // Explizit this.settings: der Composable-Parameter "settings"
                // (AppSettings) würde sonst WebView.getSettings() schatten.
                this.settings.javaScriptEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val url = request?.url?.toString()
                        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                            onOpenLink(url)
                            return true
                        }
                        return false
                    }
                }
            }
        },
        update = { webView ->
            // Nur neu laden, wenn sich das Dokument wirklich geändert hat – sonst
            // verliert jede Recomposition (z. B. Lesezeichen-Toggle) den Scrollstand.
            if (webView.tag != document) {
                webView.tag = document
                webView.setBackgroundColor(palette.background.toArgb())
                webView.loadDataWithBaseURL(baseUrl, document, "text/html", "UTF-8", null)
            }
        },
    )
}

/** Baut das vollständige HTML-Dokument: Überschrift + Artikelinhalt + Lese-CSS. */
private fun buildArticleDocument(
    html: String,
    title: String,
    fontSizeCss: Int,
    linkColorCss: String,
    palette: ReaderPalette.Colors,
    settings: AppSettings,
    showImages: Boolean,
): String {
    val fontFamily = if (settings.readerSerif) {
        "Georgia, 'Times New Roman', serif"
    } else {
        "'Roboto', 'Segoe UI', system-ui, sans-serif"
    }
    val lineHeight = settings.readerLineHeightPercent / 100f
    val imageCss = if (showImages) "" else "img { display: none !important; }"
    // Viele Artikel enthalten selbst eine H1 (WordPress-/Feed-HTML) – dann
    // keine zweite injizieren.
    val titleHeader = if (html.contains("<h1", ignoreCase = true)) "" else "<h1>${escapeHtml(title)}</h1>"

    return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
html, body { margin: 0; padding: 0; background: ${palette.backgroundCss}; }
body {
    font-family: $fontFamily;
    font-size: ${fontSizeCss}px;
    line-height: $lineHeight;
    color: ${palette.textCss};
    background: ${palette.backgroundCss};
    max-width: ${settings.readerMaxWidthDp}px;
    margin: 0 auto;
    padding: ${settings.readerPaddingDp}px;
    word-wrap: break-word;
    overflow-wrap: break-word;
}
h1 { font-size: 1.45em; line-height: 1.25; margin: 0 0 0.4em; }
h2, h3 { line-height: 1.3; }
p { margin: 0 0 1em; }
/* Bildbrüche: Feed-/Artikel-HTML enthält oft Container mit festem Inline-
   width (z. B. WordPress "wp-caption" mit style="width: 1148px") – dann
   bezieht sich img max-width:100% auf diesen Container statt auf die Seite.
   Deshalb Container UND Medien hart begrenzen, Media-Höhe immer automatisch. */
img, picture, video, svg, iframe, embed, object { max-width: 100% !important; height: auto !important; }
img { border-radius: 8px; }
div, figure, table, blockquote, ul, ol, p, h1, h2, h3, h4, h5, h6 { max-width: 100%; }
$imageCss
figure { margin: 1em 0; }
figcaption, .wp-caption-text { font-size: 0.85em; opacity: 0.7; }
a { color: $linkColorCss; }
blockquote { margin: 1em 0; padding: 0.25em 1em; border-left: 3px solid rgba(128,128,128,0.5); }
pre { white-space: pre-wrap; background: rgba(128,128,128,0.14); padding: 0.75em; border-radius: 8px; font-size: 0.9em; }
code { background: rgba(128,128,128,0.14); padding: 0.1em 0.3em; border-radius: 4px; font-size: 0.92em; }
table { border-collapse: collapse; }
th, td { border: 1px solid rgba(128,128,128,0.35); padding: 0.4em 0.6em; }
</style>
</head>
<body>
$titleHeader
$html
</body>
</html>"""
}

// ---- Lese-Einstellungen direkt im Lesemodus (Google-Books-Stil) ----

private const val READER_FONT_MIN = 13
private const val READER_FONT_MAX = 26
private const val READER_LINE_MIN = 120
private const val READER_LINE_MAX = 200
private const val READER_LINE_STEP = 10

/**
 * Overlay-Panel für Text und Farbwelt, angelehnt an Google Books: Die
 * Änderungen werden sofort gespeichert und wirken live auf den Artikeltext
 * hinter dem Panel. Ohne Artikelinhalt zeigt das Panel eine Lorem-ipsum-
 * Vorschau mit den aktuellen Einstellungen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
    settings: AppSettings,
    showPreview: Boolean,
    onDismiss: () -> Unit,
    onTheme: (ReaderTheme) -> Unit,
    onFontSize: (Int) -> Unit,
    onLineHeight: (Int) -> Unit,
    onSerif: (Boolean) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text(stringResource(R.string.reader_tab_text)) },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text(stringResource(R.string.reader_tab_display)) },
                )
            }
            if (tab == 0) {
                Spacer(modifier = Modifier.height(8.dp))
                StepperRow(
                    label = stringResource(R.string.settings_reader_font_size_short),
                    value = "${settings.readerFontSizeSp} sp",
                    buttonLabels = "A−" to "A+",
                    canDecrease = settings.readerFontSizeSp > READER_FONT_MIN,
                    canIncrease = settings.readerFontSizeSp < READER_FONT_MAX,
                    onDecrease = { onFontSize((settings.readerFontSizeSp - 1).coerceAtLeast(READER_FONT_MIN)) },
                    onIncrease = { onFontSize((settings.readerFontSizeSp + 1).coerceAtMost(READER_FONT_MAX)) },
                )
                StepperRow(
                    label = stringResource(R.string.reader_line_height_short),
                    value = "${settings.readerLineHeightPercent} %",
                    buttonLabels = "−" to "+",
                    canDecrease = settings.readerLineHeightPercent > READER_LINE_MIN,
                    canIncrease = settings.readerLineHeightPercent < READER_LINE_MAX,
                    onDecrease = {
                        onLineHeight(
                            (settings.readerLineHeightPercent - READER_LINE_STEP).coerceAtLeast(READER_LINE_MIN),
                        )
                    },
                    onIncrease = {
                        onLineHeight(
                            (settings.readerLineHeightPercent + READER_LINE_STEP).coerceAtMost(READER_LINE_MAX),
                        )
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = settings.readerSerif,
                        onClick = { onSerif(true) },
                        label = { Text(stringResource(R.string.reader_font_serif_short)) },
                    )
                    FilterChip(
                        selected = !settings.readerSerif,
                        onClick = { onSerif(false) },
                        label = { Text(stringResource(R.string.reader_font_sans_short)) },
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_reader_theme),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ThemeSwatch(
                        label = stringResource(R.string.settings_reader_theme_light),
                        background = Brush.verticalGradient(listOf(Color.White, Color.White)),
                        iconTint = Color(0xFF1C1B1F),
                        selected = settings.readerTheme == ReaderTheme.LIGHT,
                        onSelect = { onTheme(ReaderTheme.LIGHT) },
                    )
                    ThemeSwatch(
                        label = stringResource(R.string.settings_reader_theme_sepia),
                        background = Brush.verticalGradient(listOf(Color(0xFFF4ECD8), Color(0xFFF4ECD8))),
                        iconTint = Color(0xFF5B4636),
                        selected = settings.readerTheme == ReaderTheme.SEPIA,
                        onSelect = { onTheme(ReaderTheme.SEPIA) },
                    )
                    ThemeSwatch(
                        label = stringResource(R.string.settings_reader_theme_dark),
                        background = Brush.verticalGradient(listOf(Color(0xFF121212), Color(0xFF121212))),
                        iconTint = Color(0xFFE0E0E0),
                        selected = settings.readerTheme == ReaderTheme.DARK,
                        onSelect = { onTheme(ReaderTheme.DARK) },
                    )
                    ThemeSwatch(
                        label = stringResource(R.string.settings_reader_theme_system),
                        background = Brush.horizontalGradient(listOf(Color.White, Color(0xFF121212))),
                        iconTint = Color.Gray,
                        selected = settings.readerTheme == ReaderTheme.SYSTEM,
                        onSelect = { onTheme(ReaderTheme.SYSTEM) },
                    )
                }
            }

            if (showPreview) {
                Spacer(modifier = Modifier.height(12.dp))
                ReaderSheetPreview(settings)
            }
        }
    }
}

/** Zeile mit Beschriftung, aktuellem Wert und Minus-/Plus-Stufenknöpfen. */
@Composable
private fun StepperRow(
    label: String,
    value: String,
    buttonLabels: Pair<String, String>,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDecrease, enabled = canDecrease) {
            Text(
                text = buttonLabels.first,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        TextButton(onClick = onIncrease, enabled = canIncrease) {
            Text(
                text = buttonLabels.second,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Farbfeld wie in Google Books: Kachel in der Themenfarbe mit Haken. */
@Composable
private fun ThemeSwatch(
    label: String,
    background: Brush,
    iconTint: Color,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(background)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    shape = RoundedCornerShape(8.dp),
                )
                .clickable(onClick = onSelect),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = iconTint)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

/** Lorem-ipsum-Vorschau im Panel, wenn kein Artikeltext hinter dem Panel liegt. */
@Composable
private fun ReaderSheetPreview(settings: AppSettings) {
    val palette = ReaderPalette.forTheme(settings.readerTheme, isSystemInDarkTheme())
    val fontFamily = if (settings.readerSerif) FontFamily.Serif else FontFamily.SansSerif
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.background)
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_reader_preview_title),
            color = palette.text,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (settings.readerFontSizeSp + 2).sp,
            lineHeight = ((settings.readerFontSizeSp + 2) * settings.readerLineHeightPercent / 100).sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_reader_preview_text),
            color = palette.text,
            fontFamily = fontFamily,
            fontSize = settings.readerFontSizeSp.sp,
            lineHeight = (settings.readerFontSizeSp * settings.readerLineHeightPercent / 100).sp,
        )
    }
}
