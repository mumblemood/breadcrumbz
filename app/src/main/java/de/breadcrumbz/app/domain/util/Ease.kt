package de.breadcrumbz.app.domain.util

import kotlin.math.exp

/**
 * Anteil des Restwegs, der in [elapsedMs] zurückgelegt wird. Unabhängig von der
 * Bildrate: Zwei halbe Schritte bringen genauso weit wie ein ganzer.
 */
fun easeShare(elapsedMs: Float, easeMs: Float): Float =
    if (easeMs <= 0f) 1f else 1f - exp(-elapsedMs.coerceIn(0f, 100f) / easeMs)
