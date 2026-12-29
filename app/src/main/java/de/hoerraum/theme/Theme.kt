// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package de.hoerraum.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import de.hoerraum.R
import android.os.Build

/** Porcelain and violet. */
private val Light = lightColorScheme(
    primary = Color(0xFF6B35D8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF26005B),
    secondary = Color(0xFF65558F),
    secondaryContainer = Color(0xFFE9DDFF),
    onSecondaryContainer = Color(0xFF21005D),
    tertiary = Color(0xFF80552A),
    tertiaryContainer = Color(0xFFFFDDB0),
    onTertiaryContainer = Color(0xFF2B1700),
    error = Color(0xFFAC372E),
    background = Color(0xFFFAF7FC),
    onBackground = Color(0xFF1D1A22),
    surface = Color(0xFFFAF7FC),
    onSurface = Color(0xFF1D1A22),
    surfaceVariant = Color(0xFFE9E0EE),
    onSurfaceVariant = Color(0xFF4B4455),
    outline = Color(0xFF7C7385),
    outlineVariant = Color(0xFFCEC4D7),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF4EDF8),
    surfaceContainerHighest = Color(0xFFEDE4F2)
)

/** Night palette. */
private val Dark = darkColorScheme(
    primary = Color(0xFFD2BCFF),
    onPrimary = Color(0xFF351E78),
    primaryContainer = Color(0xFF50348F),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCEC2F4),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFF6BE79),
    tertiaryContainer = Color(0xFF684F22),
    onTertiaryContainer = Color(0xFFFFDDB0),
    error = Color(0xFFF2B8B5),
    background = Color(0xFF141118),
    onBackground = Color(0xFFECE6F1),
    surface = Color(0xFF141118),
    onSurface = Color(0xFFECE6F1),
    surfaceVariant = Color(0xFF4A4453),
    onSurfaceVariant = Color(0xFFCEC4D8),
    outline = Color(0xFF978E9F),
    outlineVariant = Color(0xFF4A4453),
    surfaceContainerLowest = Color(0xFF0E0B12),
    surfaceContainerLow = Color(0xFF1B1722),
    surfaceContainer = Color(0xFF211C29),
    surfaceContainerHigh = Color(0xFF2C2535),
    surfaceContainerHighest = Color(0xFF3A3244)
)

/** Plus Jakarta Sans, bundled as one variable font. */
private val Jakarta = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.plus_jakarta_sans, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    }
)

private val Type = Typography().let { base ->
    fun TextStyle.jakarta(weight: FontWeight? = null) =
        copy(fontFamily = Jakarta, fontWeight = weight ?: fontWeight)
    Typography(
        displayLarge = base.displayLarge.jakarta(FontWeight.Bold),
        displayMedium = base.displayMedium.jakarta(FontWeight.Bold),
        displaySmall = base.displaySmall.jakarta(FontWeight.Bold),
        headlineLarge = base.headlineLarge.jakarta(FontWeight.Bold),
        headlineMedium = base.headlineMedium.jakarta(FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.jakarta(FontWeight.SemiBold),
        titleLarge = base.titleLarge.jakarta(FontWeight.Bold),
        titleMedium = base.titleMedium.jakarta(FontWeight.SemiBold),
        titleSmall = base.titleSmall.jakarta(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.jakarta(),
        bodyMedium = base.bodyMedium.jakarta(),
        bodySmall = base.bodySmall.jakarta(),
        labelLarge = base.labelLarge.jakarta(FontWeight.SemiBold),
        labelMedium = base.labelMedium.jakarta(),
        labelSmall = base.labelSmall.jakarta()
    )
}

/** [dynamic] takes the colours from the wallpaper (Material You, Android 12+). */
@Composable
fun MaterialGlassTheme(dark: Boolean, dynamic: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context)
        // White cards on a tinted page, as in the fixed scheme.
        else dynamicLightColorScheme(context).let {
            it.copy(background = it.surfaceContainer, surfaceContainer = it.surfaceContainerLowest)
        }
    } else {
        if (dark) Dark else Light
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        typography = Type,
        content = content
    )
}
