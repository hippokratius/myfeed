package de.hippokratius.myfeed.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import de.hippokratius.myfeed.R
import de.hippokratius.myfeed.core.catalog.CatalogCategory

/** Lokalisierter Anzeigename einer Katalog-Kategorie. */
@StringRes
fun CatalogCategory.labelRes(): Int = when (this) {
    CatalogCategory.NEWS -> R.string.category_news
    CatalogCategory.POLITICS -> R.string.category_politics
    CatalogCategory.REGIONAL -> R.string.category_regional
    CatalogCategory.TECH -> R.string.category_tech
    CatalogCategory.GAMING -> R.string.category_gaming
    CatalogCategory.SPORT -> R.string.category_sport
    CatalogCategory.SCIENCE -> R.string.category_science
    CatalogCategory.ECONOMY -> R.string.category_economy
    CatalogCategory.CULTURE -> R.string.category_culture
    CatalogCategory.SATIRE -> R.string.category_satire
}

/**
 * Symbol der Katalog-Kategorie (Material-Icon als Vektor, eingefärbt über die
 * Tint-Farbe des jeweiligen [androidx.compose.material3.Icon]).
 */
@DrawableRes
fun CatalogCategory.iconRes(): Int = when (this) {
    CatalogCategory.NEWS -> R.drawable.ic_category_news
    CatalogCategory.POLITICS -> R.drawable.ic_category_politics
    CatalogCategory.REGIONAL -> R.drawable.ic_category_regional
    CatalogCategory.TECH -> R.drawable.ic_category_tech
    CatalogCategory.GAMING -> R.drawable.ic_category_gaming
    CatalogCategory.SPORT -> R.drawable.ic_category_sport
    CatalogCategory.SCIENCE -> R.drawable.ic_category_science
    CatalogCategory.ECONOMY -> R.drawable.ic_category_economy
    CatalogCategory.CULTURE -> R.drawable.ic_category_culture
    CatalogCategory.SATIRE -> R.drawable.ic_category_satire
}
