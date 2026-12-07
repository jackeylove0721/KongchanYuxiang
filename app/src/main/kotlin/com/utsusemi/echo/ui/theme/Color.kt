package com.utsusemi.echo.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ---------- Atmospheric backdrop ----------

/** Top of the vertical backdrop gradient. */
val BackdropTop = Color(0xFF2E3746)

/** Middle stop of the vertical backdrop gradient. */
val BackdropMid = Color(0xFF202430)

/** Bottom of the vertical backdrop gradient. */
val BackdropBottom = Color(0xFF171923)

/** Subtle slate-lavender glow, painted in the top-right corner. */
val BackdropGlow = Color(0xFF8E9BD8)

// ---------- Floating glass surfaces ----------

/** Base color of the floating translucent dark cards. */
val GlassCard = Color(0xFF1B1E26)

/** Card fill at ~88% alpha. */
val GlassCardFill = Color(0xE01B1E26)

/** Slightly lighter glass used for nested chips and icon buttons. */
val GlassChip = Color(0xFF262B36)

/** 1.dp hairline border, white at 8% alpha. */
val GlassBorder = Color(0x14FFFFFF)

// ---------- Accents ----------

/** Periwinkle-lavender pill button fill. */
val AccentPeriwinkle = Color(0xFFB8C5F8)

/** Dark text on top of [AccentPeriwinkle]. */
val AccentOnPeriwinkle = Color(0xFF181C2A)

/** Active bottom-navigation pill. */
val NavActivePill = Color(0xFF363E52)

/** Glowing mini-player border. */
val MiniPlayerBorder = Color(0xFFA8B8FF)

/** Favorite heart red-pink. */
val FavoritePink = Color(0xFFFF5C8A)

// ---------- Text ----------

val TextPrimary = Color(0xFFF2F4FA)
val TextSecondary = Color(0xFFA9B0C4)
val TextTertiary = Color(0xFF7C8499)

// ---------- Status ----------

val StatusOk = Color(0xFF7FE0B0)
val StatusError = Color(0xFFFF8A8A)

// ---------- Palette ----------

/**
 * Every atmospheric dark-glass color token used by the app chrome and screens.
 *
 * The palette is provided through [LocalEchoPalette] so that toggling Material You wallpaper
 * colors re-themes the whole app at once; the default instance is [LeafnotePalette].
 */
@Immutable
data class EchoPalette(
  val backdropTop: Color,
  val backdropMid: Color,
  val backdropBottom: Color,
  val backdropGlow: Color,
  val glassCard: Color,
  val glassCardFill: Color,
  val glassChip: Color,
  val glassBorder: Color,
  val accent: Color,
  val onAccent: Color,
  val navActivePill: Color,
  val miniPlayerBorder: Color,
  val favoritePink: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val statusOk: Color,
  val statusError: Color,
)

/** The default Leafnote dark-glass palette, used when dynamic color is off. */
val LeafnotePalette =
  EchoPalette(
    backdropTop = BackdropTop,
    backdropMid = BackdropMid,
    backdropBottom = BackdropBottom,
    backdropGlow = BackdropGlow,
    glassCard = GlassCard,
    glassCardFill = GlassCardFill,
    glassChip = GlassChip,
    glassBorder = GlassBorder,
    accent = AccentPeriwinkle,
    onAccent = AccentOnPeriwinkle,
    navActivePill = NavActivePill,
    miniPlayerBorder = MiniPlayerBorder,
    favoritePink = FavoritePink,
    textPrimary = TextPrimary,
    textSecondary = TextSecondary,
    textTertiary = TextTertiary,
    statusOk = StatusOk,
    statusError = StatusError,
  )

/** Composition local carrying the active [EchoPalette]. */
val LocalEchoPalette = staticCompositionLocalOf { LeafnotePalette }

/** Entry point for reading the active palette inside composables. */
object EchoTheme {
  val palette: EchoPalette
    @Composable get() = LocalEchoPalette.current
}
