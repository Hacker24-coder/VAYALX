package com.example.ui.theme

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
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
    val invertedSurface: Color,
    val invertedOnSurface: Color,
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
    invertedSurface = WhiteAccent,
    invertedOnSurface = PureWhite,
    cardElevation = 1.dp,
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
    invertedSurface = BlackAccent,
    invertedOnSurface = PureBlack,
    cardElevation = 0.dp,
    isDark = true
)

val LocalVayalxColors = staticCompositionLocalOf { WhiteSemanticColors }

val VayalxShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
private fun animColor(target: Color): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 240),
        label = "theme_color_transition"
    )
    return color
}

@Composable
fun VayalxTheme(
    themeMode: VayalxAppThemeMode = VayalxAppThemeMode.WHITE,
    content: @Composable () -> Unit
) {
    val isDark = themeMode.isDark
    val targetSemantic = if (isDark) BlackSemanticColors else WhiteSemanticColors

    val bg = animColor(if (isDark) BlackCanvas else WhiteCanvas)
    val surface = animColor(if (isDark) BlackSurface else WhiteSurface)
    val surfaceVariant = animColor(if (isDark) BlackSurfaceMuted else WhiteSurfaceMuted)
    val surfaceHigh = animColor(if (isDark) BlackSurfaceHigh else WhiteSurfaceHigh)
    val primary = animColor(if (isDark) BlackAccent else WhiteAccent)
    val onPrimary = animColor(if (isDark) PureBlack else PureWhite)
    val onBg = animColor(if (isDark) BlackInk else WhiteInk)
    val onSecondaryInk = animColor(if (isDark) BlackInkSecondary else WhiteInkSecondary)
    val border = animColor(if (isDark) BlackBorder else WhiteBorder)
    val accentContainer = animColor(if (isDark) BlackAccentContainer else WhiteAccentContainer)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = accentContainer,
            onPrimaryContainer = onBg,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = surfaceVariant,
            onSecondaryContainer = onBg,
            tertiary = onSecondaryInk,
            onTertiary = onPrimary,
            tertiaryContainer = surfaceVariant,
            onTertiaryContainer = onBg,
            background = bg,
            onBackground = onBg,
            surface = surface,
            onSurface = onBg,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSecondaryInk,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceVariant,
            surfaceContainerHigh = surfaceHigh,
            outline = border,
            outlineVariant = border,
            error = primary,
            onError = onPrimary,
            errorContainer = DarkErrorBg,
            onErrorContainer = DarkErrorFg
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = accentContainer,
            onPrimaryContainer = onBg,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = surfaceVariant,
            onSecondaryContainer = onBg,
            tertiary = onSecondaryInk,
            onTertiary = onPrimary,
            tertiaryContainer = surfaceVariant,
            onTertiaryContainer = onBg,
            background = bg,
            onBackground = onBg,
            surface = surface,
            onSurface = onBg,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSecondaryInk,
            surfaceContainerLowest = surface,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceVariant,
            surfaceContainerHigh = surfaceHigh,
            outline = border,
            outlineVariant = border,
            error = primary,
            onError = onPrimary,
            errorContainer = LightErrorBg,
            onErrorContainer = LightErrorFg
        )
    }

    val animatedSemantic = targetSemantic.copy(
        hairlineBorder = border,
        subtleSurface = surfaceVariant,
        invertedSurface = primary,
        invertedOnSurface = onPrimary
    )

    CompositionLocalProvider(LocalVayalxColors provides animatedSemantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VayalxTypography,
            shapes = VayalxShapes,
            content = content
        )
    }
}
