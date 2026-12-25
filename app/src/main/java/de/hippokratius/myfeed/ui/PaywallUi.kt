package de.hippokratius.myfeed.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.data.ArticleEntity
import de.hippokratius.myfeed.settings.AppSettings

/** Kleines „Abo“-Abzeichen für Artikel, die vermutlich hinter einer Paywall liegen. */
@Composable
internal fun PaywallBadge(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = stringResource(R.string.paywall_badge_description),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(10.dp),
        )
        Spacer(modifier = Modifier.width(2.dp))
        Text(
            text = stringResource(R.string.paywall_badge),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/** Soll dieser Artikel beim Öffnen im Browser erst nachfragen? */
internal fun shouldWarnPaywall(settings: AppSettings, article: ArticleEntity): Boolean =
    settings.paywallWarnOnOpen && article.paywall == true

/**
 * Bestätigungsdialog vor dem Browser-Öffnen eines vermutlich paywalled
 * Artikels. „Kein Abo“ verwirft das Verdikt dauerhaft (paywall = false).
 */
@Composable
internal fun PaywallWarningDialog(
    article: ArticleEntity,
    onOpen: () -> Unit,
    onMarkFree: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.paywall_warning_title)) },
        text = {
            Column {
                Text(stringResource(R.string.paywall_warning_message, article.title))
                TextButton(onClick = onMarkFree) {
                    Text(stringResource(R.string.paywall_warning_mark_free))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpen) {
                Text(stringResource(R.string.paywall_warning_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
