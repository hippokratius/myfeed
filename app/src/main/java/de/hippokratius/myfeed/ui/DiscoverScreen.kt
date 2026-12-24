package de.hippokratius.myfeed.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hippokratius.myfeed.AppGraph
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.core.catalog.CatalogCategory
import de.hippokratius.myfeed.core.catalog.CatalogFeed
import de.hippokratius.myfeed.core.catalog.FeedCatalog
import de.hippokratius.myfeed.core.catalog.FeedUrls
import de.hippokratius.myfeed.fetch.FeedFetchWorker
import de.hippokratius.myfeed.settings.AppSettings
import kotlinx.coroutines.launch

/**
 * Kuratierte Feed-Vorschläge, nach Kategorie gruppiert, mit Ein-Tipp-Hinzufügen.
 * Wird als Tab-Inhalt im Quellen-Screen eingebettet (siehe [FeedsScreen]).
 *
 * Aufbau: Kategorie-Chips mit Symbolen (fix oben), darunter eine scrollende
 * Übersicht – Einleitung, dann je Kategorie ein Abschnittskopf mit Zähler und
 * eine Karte mit den Feed-Zeilen (Monogramm, Sprache, Domain, Hinzufügen).
 */
@Composable
fun DiscoverTab(graph: AppGraph) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settingsRepository.settings.collectAsState(initial = AppSettings())
    val origin = settings.activeOrigin
    val feeds by remember(origin) { graph.feedDao.observeAll(origin) }
        .collectAsState(initial = emptyList())
    val addedUrls = remember(feeds) {
        feeds.map { FeedUrls.canonical(it.url) }.toSet()
    }
    val byCategory = remember { FeedCatalog.byCategory() }
    val categories = remember(byCategory) {
        CatalogCategory.entries.filter { byCategory[it].orEmpty().isNotEmpty() }
    }

    // Kategoriename statt Enum, damit rememberSaveable ohne eigenen Saver auskommt.
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = categories.firstOrNull { it.name == selectedName }

    val addEntry: (CatalogFeed) -> Unit = { entry ->
        scope.launch {
            runCatching {
                graph.backendRegistry.current().addFeed(
                    url = entry.url,
                    title = entry.title,
                    category = context.getString(entry.category.labelRes()),
                )
            }.onSuccess {
                FeedFetchWorker.syncNow(context)
            }.onFailure { throwable ->
                Toast.makeText(context, backendErrorText(context, throwable), Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DiscoverCategoryRow(
            categories = categories,
            selected = selectedCategory,
            onSelect = { selectedName = it?.name },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "intro") {
                DiscoverIntro(
                    feedCount = FeedCatalog.feeds.size,
                    categoryCount = categories.size,
                )
            }
            if (selectedCategory == null) {
                for (category in categories) {
                    item(key = "section-${category.name}") {
                        DiscoverSectionHeader(
                            category = category,
                            count = byCategory.getValue(category).size,
                        )
                    }
                    item(key = "card-${category.name}") {
                        DiscoverFeedCard(
                            entries = byCategory.getValue(category),
                            addedUrls = addedUrls,
                            onAdd = addEntry,
                        )
                    }
                }
            } else {
                val entries = byCategory[selectedCategory].orEmpty()
                item(key = "section-${selectedCategory.name}") {
                    DiscoverSectionHeader(
                        category = selectedCategory,
                        count = entries.size,
                    )
                }
                item(key = "card-${selectedCategory.name}") {
                    DiscoverFeedCard(
                        entries = entries,
                        addedUrls = addedUrls,
                        onAdd = addEntry,
                    )
                }
            }
        }
    }
}

/** Einleitung über der Übersicht: Titel und Kennzahl des Katalogs. */
@Composable
private fun DiscoverIntro(feedCount: Int, categoryCount: Int) {
    Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
        Text(
            text = stringResource(R.string.discover_intro_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.discover_intro_subtitle, feedCount, categoryCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Horizontale Chip-Zeile „Alle“ + Katalog-Kategorien, jeweils mit Symbol. */
@Composable
private fun DiscoverCategoryRow(
    categories: List<CatalogCategory>,
    selected: CatalogCategory?,
    onSelect: (CatalogCategory?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.category_all)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_category_all),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
        items(categories, key = { it.name }) { category ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(category) },
                label = { Text(stringResource(category.labelRes())) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(category.iconRes()),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

/** Abschnittskopf einer Kategorie: Symbol im Kreis, Name und Feed-Anzahl. */
@Composable
private fun DiscoverSectionHeader(
    category: CatalogCategory,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(category.iconRes()),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(category.labelRes()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.discover_category_count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Karte einer Kategorie: alle Feed-Zeilen in einer ruhigen, abgerundeten Fläche. */
@Composable
private fun DiscoverFeedCard(
    entries: List<CatalogFeed>,
    addedUrls: Set<String>,
    onAdd: (CatalogFeed) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column {
            entries.forEachIndexed { index, entry ->
                CatalogRow(
                    entry = entry,
                    added = FeedUrls.canonical(entry.url) in addedUrls,
                    onAdd = { onAdd(entry) },
                )
                if (index < entries.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 64.dp, end = 20.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

/** Eine Feed-Zeile: Monogramm, Titel, Sprache + Domain, Hinzufügen-Schaltfläche. */
@Composable
private fun CatalogRow(
    entry: CatalogFeed,
    added: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeedMonogram(title = entry.title)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LanguagePill(entry.language)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = feedDomain(entry.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        // Gleiche Breite (48 dp) für beide Zustände, damit die Schaltflächen
        // über alle Zeilen einer Karte exakt untereinander stehen.
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (added) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.discover_added),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                FilledTonalIconButton(onClick = onAdd) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.action_add),
                    )
                }
            }
        }
    }
}

/** Farbiges Monogramm im Kreis – das Quellen-Symbol einer Zeile. */
@Composable
private fun FeedMonogram(title: String) {
    val scheme = MaterialTheme.colorScheme
    // Drei Rollen aus dem Theme, deterministisch nach Titel verteilt – passt
    // sich dynamischen Farben genauso an wie dem Fallback-Schema.
    val palette = remember(scheme.primaryContainer, scheme.secondaryContainer, scheme.tertiaryContainer) {
        listOf(
            scheme.primaryContainer to scheme.onPrimaryContainer,
            scheme.secondaryContainer to scheme.onSecondaryContainer,
            scheme.tertiaryContainer to scheme.onTertiaryContainer,
        )
    }
    val (background, foreground) = palette[(title.hashCode() and 0x7fffffff) % palette.size]
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = feedMonogram(title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = foreground,
        )
    }
}

/** Kleine Sprach-Marke („DE“/„EN“) mit ausgeschriebener Beschreibung für TalkBack. */
@Composable
private fun LanguagePill(language: String) {
    val languageRes = if (language == "de") R.string.discover_language_de else R.string.discover_language_en
    val description = stringResource(languageRes)
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = language.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = 5.dp, vertical = 1.dp)
                .semantics { contentDescription = description },
        )
    }
}

/**
 * Ein bis zwei Anfangsbuchstaben aus den prägenden Wörtern des Feed-Namens
 * („Süddeutsche Zeitung“ → „SZ“, „heise online“ → „HO“), ohne führende Artikel.
 */
private val MONOGRAM_SKIP_WORDS = setOf("der", "die", "das", "the", "le", "la", "les", "el")

internal fun feedMonogram(title: String): String {
    val words = title.split(Regex("[\\s/|]+")).filter { it.isNotBlank() }
    val significant = words.filterNot { it.lowercase() in MONOGRAM_SKIP_WORDS }.ifEmpty { words }
    val letters = significant
        .mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
        .take(2)
    return letters.joinToString("").uppercase().ifEmpty { "?" }
}

/** Host der Feed-URL ohne „www.“ und Protokoll – als kurze Quellenzeile. */
internal fun feedDomain(url: String): String {
    val host = url.substringAfter("://", url).substringBefore('/').substringBefore('?')
    return host.removePrefix("www.")
}
