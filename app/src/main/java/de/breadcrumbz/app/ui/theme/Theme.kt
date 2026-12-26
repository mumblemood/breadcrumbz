package de.breadcrumbz.app.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat

// Alle Farben kommen aus dem Theme, unabhängig vom Dunkelmodus des Handys.
private fun Palette.toColorScheme(): ColorScheme = lightColorScheme(
    primary = ink,
    onPrimary = paperCard,
    primaryContainer = parchment,
    onPrimaryContainer = ink,
    secondary = copper,
    onSecondary = paperCard,
    secondaryContainer = parchment,
    onSecondaryContainer = ink,
    tertiary = riverBlue,
    onTertiary = paperCard,
    error = sealRed,
    onError = paperCard,
    background = paper,
    onBackground = ink,
    surface = paper,
    onSurface = ink,
    surfaceVariant = paperCard,
    onSurfaceVariant = sepia,
    surfaceTint = paper,
    outline = ink,
    outlineVariant = parchmentEdge,
    surfaceBright = paperCard,
    surfaceDim = parchment,
    surfaceContainerLowest = paperCard,
    surfaceContainerLow = paperCard,
    surfaceContainer = paperCard,
    surfaceContainerHigh = paperCard,
    surfaceContainerHighest = parchment,
)

@Composable
fun BreadcrumbzTheme(
    look: Look = Look(),
    content: @Composable () -> Unit,
) {
    // Vor dem Inhalt setzen: alles darunter liest schon die neuen Farben.
    if (ActiveLook.current != look) ActiveLook.current = look

    val window = (LocalView.current.context as? Activity)?.window
    val view = LocalView.current
    SideEffect {
        window ?: return@SideEffect
        val paper = look.theme.palette.paper.toArgb()
        @Suppress("DEPRECATION")
        window.statusBarColor = paper
        window.setBackgroundDrawable(ColorDrawable(paper))
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !look.theme.dark
    }

    MaterialTheme(
        colorScheme = remember(look.theme) { look.theme.palette.toColorScheme() },
        typography = remember(look.font) { typographyOf(fontSetOf(look.font)) },
        content = content,
    )
}

/** Ecke im Stil des geltenden Themes; [this] ist das Maß der Reisekarte. */
val Dp.themedCorner: Dp get() = this * ActiveLook.current.theme.roundness

/** Rahmendicke im Stil des geltenden Themes; [this] ist das Maß der Reisekarte. */
val Dp.themedLine: Dp get() = this * ActiveLook.current.theme.lineWeight
