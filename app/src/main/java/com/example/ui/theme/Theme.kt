package com.example.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore by preferencesDataStore(name = "vayalx_theme_prefs")

enum class VayalxAppThemeMode(
    val id: String,
    val displayName: String,
    val isDark: Boolean
) {
    WHITE(
        id = "white",
        displayName = "White",
        isDark = false
    ),
    BLACK(
        id = "black",
        displayName = "Black",
        isDark = true
    );

    companion object {
        fun fromId(id: String?): VayalxAppThemeMode =
            entries.firstOrNull { it.id == id } ?: WHITE
    }
}

class ThemePreferences(private val context: Context) {
    private val keyTheme = stringPreferencesKey("vayalx_theme_mode")

    val themeFlow: Flow<VayalxAppThemeMode> = context.themeDataStore.data.map { prefs ->
        VayalxAppThemeMode.fromId(prefs[keyTheme])
    }

    suspend fun setTheme(mode: VayalxAppThemeMode) {
        context.themeDataStore.edit { prefs ->
            prefs[keyTheme] = mode.id
        }
    }
}

@Immutable
data class VayalxSemanticColors(
    val hairlineBorder: Color,
    val verifiedBg: Color,
    val verifiedFg: Color,
    val pendingBg: Color,
    val pendingFg: Color,
    val errorBg: Color,
    val errorFg: Color,
    val infoBg: Color,
    val infoFg: Color,
    val subtleSurface: Color,
    val cardElevation: Dp,
    val isDark: Boolean
)

private val WhiteSemanticColors = VayalxSemanticColors(
    hairlineBorder = WhiteBorder,
    verifiedBg = LightVerifiedBg,
    verifiedFg = LightVerifiedFg,
    pendingBg = LightPendingBg,
    pendingFg = LightPendingFg,
    errorBg = LightErrorBg,
    errorFg = LightErrorFg,
    infoBg = LightInfoBg,
    infoFg = LightInfoFg,
    subtleSurface = WhiteSurfaceMuted,
    cardElevation = 0.dp,
    isDark = false
)

private val BlackSemanticColors = VayalxSemanticColors(
    hairlineBorder = BlackBorder,
    verifiedBg = DarkVerifiedBg,
    verifiedFg = DarkVerifiedFg,
    pendingBg = DarkPendingBg,
    pendingFg = DarkPendingFg,
    errorBg = DarkErrorBg,
    errorFg = DarkErrorFg,
    infoBg = DarkInfoBg,
    infoFg = DarkInfoFg,
    subtleSurface = BlackSurfaceMuted,
    cardElevation = 0.dp,
    isDark = true
)

val LocalVayalxColors = staticCompositionLocalOf { WhiteSemanticColors }

private val WhiteColorScheme = lightColorScheme(
    primary = WhiteAccent,
    onPrimary = PureWhite,
    primaryContainer = WhiteAccentContainer,
    onPrimaryContainer = WhiteInk,
    secondary = WhiteAccent,
    onSecondary = PureWhite,
    secondaryContainer = WhiteSurfaceMuted,
    onSecondaryContainer = WhiteInk,
    tertiary = WhiteInkSecondary,
    onTertiary = PureWhite,
    tertiaryContainer = WhiteSurfaceMuted,
    onTertiaryContainer = WhiteInk,
    background = PureWhite,
    onBackground = WhiteInk,
    surface = WhiteSurface,
    onSurface = WhiteInk,
    surfaceVariant = WhiteSurfaceMuted,
    onSurfaceVariant = WhiteInkSecondary,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = PureWhite,
    surfaceContainer = WhiteSurfaceMuted,
    surfaceContainerHigh = WhiteSurfaceHigh,
    outline = WhiteBorder,
    outlineVariant = WhiteBorder,
    error = WhiteAccent,
    onError = PureWhite,
    errorContainer = LightErrorBg,
    onErrorContainer = LightErrorFg
)

private val BlackColorScheme = darkColorScheme(
    primary = BlackAccent,
    onPrimary = PureBlack,
    primaryContainer = BlackAccentContainer,
    onPrimaryContainer = BlackInk,
    secondary = BlackAccent,
    onSecondary = PureBlack,
    secondaryContainer = BlackSurfaceMuted,
    onSecondaryContainer = BlackInk,
    tertiary = BlackInkSecondary,
    onTertiary = PureBlack,
    tertiaryContainer = BlackSurfaceMuted,
    onTertiaryContainer = BlackInk,
    background = PureBlack,
    onBackground = BlackInk,
    surface = BlackSurface,
    onSurface = BlackInk,
    surfaceVariant = BlackSurfaceMuted,
    onSurfaceVariant = BlackInkSecondary,
    surfaceContainerLowest = PureBlack,
    surfaceContainerLow = BlackSurface,
    surfaceContainer = BlackSurfaceMuted,
    surfaceContainerHigh = BlackSurfaceHigh,
    outline = BlackBorder,
    outlineVariant = BlackBorder,
    error = BlackAccent,
    onError = PureBlack,
    errorContainer = DarkErrorBg,
    onErrorContainer = DarkErrorFg
)

val VayalxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun VayalxTheme(
    themeMode: VayalxAppThemeMode = VayalxAppThemeMode.WHITE,
    content: @Composable () -> Unit
) {
    val (colorScheme, semantic) = when (themeMode) {
        VayalxAppThemeMode.WHITE -> WhiteColorScheme to WhiteSemanticColors
        VayalxAppThemeMode.BLACK -> BlackColorScheme to BlackSemanticColors
    }

    CompositionLocalProvider(LocalVayalxColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VayalxTypography,
            shapes = VayalxShapes,
            content = content
        )
    }
}
