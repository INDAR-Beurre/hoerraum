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

/** Paper and spruce. */
private val Light = lightColorScheme(
    primary = Color(0xFF075953),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EDE6),
    onPrimaryContainer = Color(0xFF003D38),
    secondary = Color(0xFF285F53),
    secondaryContainer = Color(0xFFD5EDE6),
    onSecondaryContainer = Color(0xFF003D38),
    tertiary = Color(0xFF71572B),
    tertiaryContainer = Color(0xFFF9E4AC),
    onTertiaryContainer = Color(0xFF362C14),
    error = Color(0xFFAC372E),
    background = Color(0xFFF7F8F3),
    onBackground = Color(0xFF152725),
    surface = Color(0xFFF7F8F3),
    onSurface = Color(0xFF152725),
    surfaceVariant = Color(0xFFDFE9E4),
    onSurfaceVariant = Color(0xFF50635F),
    outline = Color(0xFF72817B),
    outlineVariant = Color(0xFFC8D6CF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEBF0E9),
    surfaceContainerHighest = Color(0xFFE1E9E2)
)

/** Night palette. */
private val Dark = darkColorScheme(
    primary = Color(0xFFBEEED3),
    onPrimary = Color(0xFF07372F),
    primaryContainer = Color(0xFF224F46),
    onPrimaryContainer = Color(0xFFD5EDE6),
    secondary = Color(0xFFA2D8CE),
    secondaryContainer = Color(0xFF224F46),
    onSecondaryContainer = Color(0xFFD5EDE6),
    tertiary = Color(0xFFF8D593),
    tertiaryContainer = Color(0xFF654819),
    onTertiaryContainer = Color(0xFFF9E4AC),
    error = Color(0xFFF2B8B5),
    background = Color(0xFF101719),
    onBackground = Color(0xFFEAF3EC),
    surface = Color(0xFF101719),
    onSurface = Color(0xFFEAF3EC),
    surfaceVariant = Color(0xFF394844),
    onSurfaceVariant = Color(0xFFB7CAC4),
    outline = Color(0xFF92A59D),
    outlineVariant = Color(0xFF394844),
    surfaceContainerLowest = Color(0xFF0B1012),
    surfaceContainerLow = Color(0xFF152124),
    surfaceContainer = Color(0xFF1B282B),
    surfaceContainerHigh = Color(0xFF253437),
    surfaceContainerHighest = Color(0xFF334244)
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
