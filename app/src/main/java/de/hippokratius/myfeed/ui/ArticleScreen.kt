package de.hippokratius.myfeed.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import de.hippokratius.myfeed.AppGraph
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.data.ArticleEntity
import de.hippokratius.myfeed.data.Origin
import de.hippokratius.myfeed.settings.AppSettings
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.flowOf

/** Escaped HTML-Sonderzeichen, bevor der Titel ins Lese-Dokument wandert. */
private fun escapeHtml(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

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

    // Volltext-Nachladen (Stufe 2): nur lokale Artikel ohne Feed-Inhalt, kein Retry in dieser Sitzung.
    var fullTextFailed by remember(articleId) { mutableStateOf(false) }
    LaunchedEffect(article?.id, article?.contentHtml) {
        val current = article ?: return@LaunchedEffect
        if (current.origin == Origin.LOCAL &&
            current.contentHtml.isNullOrBlank() &&
            current.link.isNotBlank() &&
            !fullTextFailed
        ) {
            val html = graph.articleContentFetcher.fetchFullText(current)
            if (html != null) {
                graph.articleDao.updateContent(current.id, html)
            } else {
                fullTextFailed = true
            }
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

                val hasContent = !current.contentHtml.isNullOrBlank()
                val showLoading = !hasContent && current.origin == Origin.LOCAL && !fullTextFailed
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
    val density = LocalDensity.current
    val fontSizePx = with(density) { settings.readerFontSizeSp.sp.toPx() }.roundToInt()
    val linkColorCss = "#%06X".format(MaterialTheme.colorScheme.primary.toArgb() and 0xFFFFFF)
    val palette = ReaderPalette.forTheme(settings.readerTheme, isSystemInDarkTheme())
    val document = remember(html, title, settings, showImages, fontSizePx, linkColorCss, palette) {
        buildArticleDocument(html, title, fontSizePx, linkColorCss, palette, settings, showImages)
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
    fontSizePx: Int,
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

    return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
html, body { margin: 0; padding: 0; background: ${palette.backgroundCss}; }
body {
    font-family: $fontFamily;
    font-size: ${fontSizePx}px;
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
img { max-width: 100%; height: auto; border-radius: 8px; }
$imageCss
figure { margin: 1em 0; }
figcaption { font-size: 0.85em; opacity: 0.7; }
a { color: $linkColorCss; }
blockquote { margin: 1em 0; padding: 0.25em 1em; border-left: 3px solid rgba(128,128,128,0.5); }
pre { white-space: pre-wrap; background: rgba(128,128,128,0.14); padding: 0.75em; border-radius: 8px; font-size: 0.9em; }
code { background: rgba(128,128,128,0.14); padding: 0.1em 0.3em; border-radius: 4px; font-size: 0.92em; }
table { border-collapse: collapse; width: 100%; }
th, td { border: 1px solid rgba(128,128,128,0.35); padding: 0.4em 0.6em; }
video, iframe { max-width: 100%; }
</style>
</head>
<body>
<h1>${escapeHtml(title)}</h1>
$html
</body>
</html>"""
}
