package de.hippokratius.myfeed.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.hippokratius.myfeed.AppGraph
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.settings.AppSettings
import de.hippokratius.myfeed.settings.ReaderTheme
import de.hippokratius.myfeed.widget.RssWidget
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val REFRESH_INTERVALS = listOf(15, 30, 60, 180)
private val MAX_AGES = listOf(3, 7, 14)

/** Aufbewahrung für Archiv bzw. Lesezeichen – nie kürzer als die normale Aufbewahrung wirksam. */
private val SAVED_MAX_AGES = listOf(7, 14, 30, 60)

// ---- Leseansicht ----

private val READER_FONT_SIZES = (13..26).toList()
private val READER_LINE_HEIGHTS = (120..200 step 10).toList()
private val READER_MAX_WIDTHS = listOf(480, 560, 640, 720, 800, 900, 1000)
private val READER_PADDINGS = listOf(8, 12, 16, 20, 24, 32, 40)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    graph: AppGraph,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settingsRepository.settings.collectAsState(initial = AppSettings())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.action_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_refresh_interval))
            SteppedSliderRow(
                values = REFRESH_INTERVALS,
                selectedValue = settings.refreshIntervalMinutes,
                labelRes = R.string.settings_minutes,
                onValueSelected = { minutes ->
                    scope.launch { graph.settingsRepository.setRefreshIntervalMinutes(minutes) }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_max_age))
            SteppedSliderRow(
                values = MAX_AGES,
                selectedValue = settings.maxAgeDays,
                labelRes = R.string.settings_days,
                onValueSelected = { days ->
                    scope.launch { graph.settingsRepository.setMaxAgeDays(days) }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_archive_max_age))
            Text(
                text = stringResource(R.string.settings_archive_max_age_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SteppedSliderRow(
                values = SAVED_MAX_AGES,
                selectedValue = settings.archiveMaxAgeDays,
                labelRes = R.string.settings_days,
                onValueSelected = { days ->
                    scope.launch { graph.settingsRepository.setArchiveMaxAgeDays(days) }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_bookmark_max_age))
            Text(
                text = stringResource(R.string.settings_bookmark_max_age_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SteppedSliderRow(
                values = SAVED_MAX_AGES,
                selectedValue = settings.bookmarkMaxAgeDays,
                labelRes = R.string.settings_days,
                onValueSelected = { days ->
                    scope.launch { graph.settingsRepository.setBookmarkMaxAgeDays(days) }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SwitchRow(
                label = stringResource(R.string.settings_show_images),
                checked = settings.showImages,
                onCheckedChange = { checked ->
                    scope.launch {
                        graph.settingsRepository.setShowImages(checked)
                        graph.syncPostProcessor.regroupAndRefreshWidget()
                    }
                },
            )
            SwitchRow(
                label = stringResource(R.string.settings_grouping),
                checked = settings.groupingEnabled,
                onCheckedChange = { checked ->
                    scope.launch {
                        graph.settingsRepository.setGroupingEnabled(checked)
                        graph.syncPostProcessor.regroupAndRefreshWidget()
                    }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_word_filter))
            Text(
                text = stringResource(R.string.settings_word_filter_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            var newWord by remember { mutableStateOf("") }
            val addWord: () -> Unit = {
                val word = newWord.trim()
                if (word.isNotEmpty()) {
                    newWord = ""
                    scope.launch {
                        graph.settingsRepository.addFilterWord(word)
                        RssWidget.updateAll(context)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newWord,
                    onValueChange = { newWord = it },
                    label = { Text(stringResource(R.string.settings_word_filter_add_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addWord() }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = addWord, enabled = newWord.isNotBlank()) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.settings_word_filter_add_label),
                    )
                }
            }

            settings.filterWords.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { word ->
                FilterWordRow(
                    word = word,
                    onDelete = {
                        scope.launch {
                            graph.settingsRepository.removeFilterWord(word)
                            RssWidget.updateAll(context)
                        }
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SectionTitle(stringResource(R.string.settings_reader_title))
            Text(
                text = stringResource(R.string.settings_reader_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SwitchRow(
                label = stringResource(R.string.settings_reader_open_in_reader),
                checked = settings.openInReader,
                onCheckedChange = { checked ->
                    scope.launch { graph.settingsRepository.setOpenInReader(checked) }
                },
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.settings_reader_theme),
                style = MaterialTheme.typography.bodyLarge,
            )
            ReaderThemeRow(selected = settings.readerTheme) { theme ->
                scope.launch { graph.settingsRepository.setReaderTheme(theme) }
            }
            Spacer(modifier = Modifier.height(8.dp))

            SteppedSliderRow(
                values = READER_FONT_SIZES,
                selectedValue = settings.readerFontSizeSp,
                labelRes = R.string.settings_reader_font_size,
                onValueSelected = { size ->
                    scope.launch { graph.settingsRepository.setReaderFontSizeSp(size) }
                },
            )
            SteppedSliderRow(
                values = READER_LINE_HEIGHTS,
                selectedValue = settings.readerLineHeightPercent,
                labelRes = R.string.settings_reader_line_height,
                onValueSelected = { percent ->
                    scope.launch { graph.settingsRepository.setReaderLineHeightPercent(percent) }
                },
            )
            SwitchRow(
                label = stringResource(R.string.settings_reader_serif),
                checked = settings.readerSerif,
                onCheckedChange = { checked ->
                    scope.launch { graph.settingsRepository.setReaderSerif(checked) }
                },
            )
            SteppedSliderRow(
                values = READER_MAX_WIDTHS,
                selectedValue = settings.readerMaxWidthDp,
                labelRes = R.string.settings_reader_max_width,
                onValueSelected = { width ->
                    scope.launch { graph.settingsRepository.setReaderMaxWidthDp(width) }
                },
            )
            Text(
                text = stringResource(R.string.settings_reader_max_width_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SteppedSliderRow(
                values = READER_PADDINGS,
                selectedValue = settings.readerPaddingDp,
                labelRes = R.string.settings_reader_padding,
                onValueSelected = { padding ->
                    scope.launch { graph.settingsRepository.setReaderPaddingDp(padding) }
                },
            )

            Spacer(modifier = Modifier.height(12.dp))
            ReaderPreview(settings = settings)

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            NextcloudSettingsSection(graph = graph, settings = settings)
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

/** Slider, der nur auf den Positionen aus [values] einrastet; Marker werden beschriftet. */
@Composable
private fun SteppedSliderRow(
    values: List<Int>,
    selectedValue: Int,
    @StringRes labelRes: Int,
    onValueSelected: (Int) -> Unit,
) {
    val selectedIndex = values.indexOf(selectedValue).takeIf { it >= 0 }
        ?: values.indices.minBy { abs(values[it] - selectedValue) }
    var sliderIndex by remember(selectedIndex) { mutableFloatStateOf(selectedIndex.toFloat()) }
    val currentValue = values[sliderIndex.roundToInt().coerceIn(values.indices)]

    Text(
        text = stringResource(labelRes, currentValue),
        style = MaterialTheme.typography.bodyLarge,
    )
    Slider(
        value = sliderIndex,
        onValueChange = { sliderIndex = it },
        valueRange = 0f..(values.size - 1).toFloat(),
        steps = values.size - 2,
        onValueChangeFinished = {
            val value = values[sliderIndex.roundToInt().coerceIn(values.indices)]
            if (value != selectedValue) onValueSelected(value)
        },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        values.forEach { value ->
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FilterWordRow(word: String, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = word,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.settings_word_filter_remove, word),
            )
        }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@StringRes
private fun readerThemeLabel(theme: ReaderTheme): Int = when (theme) {
    ReaderTheme.SYSTEM -> R.string.settings_reader_theme_system
    ReaderTheme.LIGHT -> R.string.settings_reader_theme_light
    ReaderTheme.DARK -> R.string.settings_reader_theme_dark
    ReaderTheme.SEPIA -> R.string.settings_reader_theme_sepia
}

/** Farbwelt-Auswahl der Leseansicht als horizontale Chip-Zeile. */
@Composable
private fun ReaderThemeRow(selected: ReaderTheme, onSelect: (ReaderTheme) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ReaderTheme.entries) { theme ->
            FilterChip(
                selected = theme == selected,
                onClick = { onSelect(theme) },
                label = { Text(stringResource(readerThemeLabel(theme))) },
            )
        }
    }
}

/** Live-Vorschau der Lese-Typografie mit den aktuellen Einstellungen. */
@Composable
private fun ReaderPreview(settings: AppSettings) {
    val palette = ReaderPalette.forTheme(settings.readerTheme, isSystemInDarkTheme())
    val fontFamily = if (settings.readerSerif) FontFamily.Serif else FontFamily.SansSerif
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
