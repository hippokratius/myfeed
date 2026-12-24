package de.hippokratius.myfeed.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import de.hippokratius.myfeed.AppGraph
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.data.ArticleEntity
import de.hippokratius.myfeed.settings.AppSettings
import java.io.File
import kotlinx.coroutines.launch

/**
 * Extralisten für gemerkte und geöffnete Artikel: Der Lesezeichen-Tab zeigt
 * alle mit Lesezeichen versehenen Artikel, der Archiv-Tab alle jemals
 * geöffneten. Beide überleben die normale Aufbewahrungsdauer des Feeds
 * (einstellbar in den Einstellungen).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(
    graph: AppGraph,
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val settings by graph.settingsRepository.settings.collectAsState(initial = AppSettings())
    val origin = settings.activeOrigin
    val bookmarked by remember(origin) { graph.articleDao.observeBookmarked(origin) }
        .collectAsState(initial = emptyList())
    val archived by remember(origin) { graph.articleDao.observeArchived(origin) }
        .collectAsState(initial = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.saved_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.tab_bookmarks)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.tab_archive)) },
                )
            }
            val articles = if (selectedTab == 0) bookmarked else archived
            val openInReader = settings.openInReader
            // Vermutlich paywallede Artikel fragen vor dem Browser-Öffnen nach.
            var paywallPrompt by remember { mutableStateOf<ArticleEntity?>(null) }
            val openInBrowser: (ArticleEntity) -> Unit = { article ->
                if (shouldWarnPaywall(settings, article)) {
                    paywallPrompt = article
                } else {
                    openArticleAndArchive(context, graph, article)
                }
            }
            val onOpen: (ArticleEntity) -> Unit = { article ->
                if (openInReader) {
                    onOpenReader(article.id)
                } else {
                    openInBrowser(article)
                }
            }
            val onSecondaryAction: (ArticleEntity) -> Unit = { article ->
                if (openInReader) {
                    openInBrowser(article)
                } else {
                    onOpenReader(article.id)
                }
            }
            if (articles.isEmpty()) {
                Text(
                    text = stringResource(
                        if (selectedTab == 0) {
                            R.string.saved_empty_bookmarks
                        } else {
                            R.string.saved_empty_archive
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(articles, key = { it.id }) { article ->
                        SavedArticleRow(
                            article = article,
                            graph = graph,
                            showImages = settings.showImages,
                            onOpen = onOpen,
                            onSecondaryAction = onSecondaryAction,
                            secondaryIsReader = !openInReader,
                        )
                        HorizontalDivider()
                    }
                }
            }

            paywallPrompt?.let { article ->
                PaywallWarningDialog(
                    article = article,
                    onOpen = {
                        paywallPrompt = null
                        openArticleAndArchive(context, graph, article)
                    },
                    onMarkFree = {
                        paywallPrompt = null
                        graph.applicationScope.launch { graph.articleDao.dismissPaywall(article.id) }
                    },
                    onDismiss = { paywallPrompt = null },
                )
            }
        }
    }
}

@Composable
private fun SavedArticleRow(
    article: ArticleEntity,
    graph: AppGraph,
    showImages: Boolean,
    onOpen: (ArticleEntity) -> Unit,
    onSecondaryAction: (ArticleEntity) -> Unit,
    secondaryIsReader: Boolean,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(article) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = article.title,
                style = MaterialTheme.typography.bodyLarge,
            )
            val relativeTime = DateUtils.getRelativeTimeSpanString(
                article.publishedAt,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
            Text(
                text = "${article.sourceTitle} · $relativeTime",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Lokales Thumb zuerst, sonst lädt Coil das Remote-Bild lazy (gecacht).
        val thumbModel: Any? = article.thumbPath?.let(::File) ?: article.imageUrl
        // Bei Ladefehlern (z. B. 403 vom Server) einklappen statt leerer Fläche.
        var thumbFailed by remember(thumbModel) { mutableStateOf(false) }
        if (showImages && thumbModel != null && !thumbFailed) {
            AsyncImage(
                model = thumbModel,
                onState = { if (it is AsyncImagePainter.State.Error) thumbFailed = true },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        }
        SecondaryActionIcon(
            opensReader = secondaryIsReader,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = { onSecondaryAction(article) },
        )
        BookmarkIcon(
            article = article,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            onToggleBookmark = { toggleBookmark(graph, it) },
        )
        IconButton(onClick = { shareArticle(context, article) }) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = stringResource(R.string.action_share),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
