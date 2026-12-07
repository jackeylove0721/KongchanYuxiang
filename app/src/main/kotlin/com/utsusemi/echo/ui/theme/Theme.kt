package com.utsusemi.echo.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

private val Scrim = Color(0x99000000)

private val GlassDarkColorScheme =
  darkColorScheme(
    primary = AccentPeriwinkle,
    onPrimary = AccentOnPeriwinkle,
    primaryContainer = NavActivePill,
    onPrimaryContainer = TextPrimary,
    inversePrimary = AccentOnPeriwinkle,
    secondary = MiniPlayerBorder,
    onSecondary = AccentOnPeriwinkle,
    secondaryContainer = GlassChip,
    onSecondaryContainer = TextPrimary,
    tertiary = FavoritePink,
    onTertiary = AccentOnPeriwinkle,
    tertiaryContainer = GlassChip,
    onTertiaryContainer = FavoritePink,
    background = BackdropBottom,
    onBackground = TextPrimary,
    surface = GlassCard,
    onSurface = TextPrimary,
    surfaceVariant = GlassChip,
    onSurfaceVariant = TextSecondary,
    surfaceTint = AccentPeriwinkle,
    inverseSurface = TextPrimary,
    inverseOnSurface = AccentOnPeriwinkle,
    outline = TextTertiary,
    outlineVariant = GlassBorder,
    scrim = Scrim,
    surfaceBright = BackdropTop,
    surfaceDim = BackdropBottom,
    surfaceContainerLowest = BackdropBottom,
    surfaceContainerLow = GlassCard,
    surfaceContainer = GlassCard,
    surfaceContainerHigh = GlassChip,
    surfaceContainerHighest = NavActivePill,
  )

/**
 * Blends the dark-glass bases with a Material You [scheme] so the result keeps the atmospheric
 * Leafnote look while clearly picking up the wallpaper accent.
 */
private fun echoPaletteFrom(scheme: ColorScheme): EchoPalette {
  val base = LeafnotePalette
  return base.copy(
    backdropTop = lerp(base.backdropTop, scheme.surfaceContainer, 0.34f),
    backdropMid = lerp(base.backdropMid, scheme.surfaceContainer, 0.22f),
    backdropBottom = lerp(base.backdropBottom, scheme.surfaceContainerLowest, 0.16f),
    backdropGlow = lerp(base.backdropGlow, scheme.primary, 0.48f),
    glassCard = lerp(base.glassCard, scheme.surfaceContainer, 0.30f),
    glassCardFill = lerp(base.glassCardFill, scheme.surfaceContainer, 0.30f).copy(alpha = 0.88f),
    glassChip = lerp(base.glassChip, scheme.secondaryContainer, 0.28f),
    glassBorder = lerp(base.glassBorder, scheme.primary, 0.14f).copy(alpha = 0.08f),
    accent = lerp(base.accent, scheme.primary, 0.55f),
    onAccent = lerp(base.onAccent, scheme.onPrimary, 0.55f),
    navActivePill = lerp(base.navActivePill, scheme.primaryContainer, 0.40f),
    miniPlayerBorder = lerp(base.miniPlayerBorder, scheme.primary, 0.55f),
    textPrimary = lerp(base.textPrimary, scheme.onSurface, 0.5f),
    textSecondary = lerp(base.textSecondary, scheme.onSurfaceVariant, 0.5f),
    textTertiary = lerp(base.textTertiary, scheme.onSurfaceVariant, 0.3f),
  )
}

/**
 * 空蝉余响 theme. The app is dark-glass only, so [darkTheme] defaults to true. When
 * [dynamicColor] is enabled on Android 12+ the palette is derived from the wallpaper colors.
 */
@Composable
fun KongchanYuxiangTheme(
  darkTheme: Boolean = true,
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val useDynamicColor = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val colorScheme =
    if (useDynamicColor) dynamicDarkColorScheme(context) else GlassDarkColorScheme
  val palette =
    if (useDynamicColor) remember(colorScheme) { echoPaletteFrom(colorScheme) } else LeafnotePalette

  CompositionLocalProvider(LocalEchoPalette provides palette) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      content = content,
    )
  }
}
