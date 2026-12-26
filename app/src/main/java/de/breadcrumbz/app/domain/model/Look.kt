package de.breadcrumbz.app.domain.model

/**
 * Aussehen einer Reise. Gespeichert werden nur die Namen aus AppTheme und
 * FontChoice; null = wie in der App eingestellt.
 */
data class TripLook(
    val theme: String? = null,
    val font: String? = null,
)
