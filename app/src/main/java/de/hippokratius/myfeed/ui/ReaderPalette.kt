package de.hippokratius.myfeed.ui

import androidx.compose.ui.graphics.Color
import de.hippokratius.myfeed.settings.ReaderTheme

/**
 * Farbwelt der Leseansicht – eine Quelle für die Compose-Vorschau in den
 * Einstellungen und das injizierte WebView-CSS im ArticleScreen.
 */
internal object ReaderPalette {

    data class Colors(
        val background: Color,
        val text: Color,
        val backgroundCss: String,
        val textCss: String,
    )

    fun forTheme(theme: ReaderTheme, systemDark: Boolean): Colors = when (theme) {
        ReaderTheme.LIGHT -> Colors(Color(0xFFFFFFFF), Color(0xFF1C1B1F), "#ffffff", "#1c1b1f")
        ReaderTheme.DARK -> Colors(Color(0xFF121212), Color(0xFFE0E0E0), "#121212", "#e0e0e0")
        ReaderTheme.SEPIA -> Colors(Color(0xFFF4ECD8), Color(0xFF5B4636), "#f4ecd8", "#5b4636")
        ReaderTheme.SYSTEM -> if (systemDark) {
            Colors(Color(0xFF121212), Color(0xFFE0E0E0), "#121212", "#e0e0e0")
        } else {
            Colors(Color(0xFFFFFFFF), Color(0xFF1C1B1F), "#ffffff", "#1c1b1f")
        }
    }
}
