package de.hippokratius.myfeed.settings

/**
 * Lese-Theme der Artikelansicht – bewusst unabhängig vom App-Theme wählbar
 * (z. B. Sepia oder dunkel, während die App hell bleibt).
 */
enum class ReaderTheme(val stored: Int) {
    SYSTEM(0),
    LIGHT(1),
    DARK(2),
    SEPIA(3),
    ;

    companion object {
        fun fromStored(value: Int): ReaderTheme =
            entries.firstOrNull { it.stored == value } ?: SYSTEM
    }
}
