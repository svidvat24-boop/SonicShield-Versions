package com.example.uicomponents

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

object StitchPalette {
  // Rich Black & Crayon-Textured Volcanic Rock (Dark Theme)
  val RichBlack = Color(0xFF070709)
  val DeepObsidian = Color(0xFF0C0D10)
  val BasaltSurface = Color(0xFF131519)
  val GraphiteElevated = Color(0xFF1B1D23)
  val SlateHover = Color(0xFF24272F)

  // Mineral Grey Hairlines & Stone Accents
  val StoneBorder = Color(0xFF2C2F38)
  val StoneBorderBright = Color(0xFF454956)
  val AshGrey = Color(0xFF9EA3AE)
  val SlateDim = Color(0xFF666B77)

  // Warm Paper White Masking Contrast Colour
  val PaperWhite = Color(0xFFF2EFE9)
  val PaperWhiteSoft = Color(0xFFE0DCD3)
  val InkOnPaper = Color(0xFF070709)

  // Paper Light Palette (Light Theme)
  val PaperCanvas = Color(0xFFF5F3EE)
  val PaperSurface = Color(0xFFEBE7DE)
  val PaperElevated = Color(0xFFFAF8F4)
  val PaperBorder = Color(0xFFD2CCC0)
  val PaperBorderStrong = Color(0xFFAEA799)
  val CharcoalInk = Color(0xFF121316)
  val CharcoalSoft = Color(0xFF2E3138)
  val CharcoalMuted = Color(0xFF5A5E68)
  val CharcoalDim = Color(0xFF838791)

  // Restrained Hardware Instrument Indicators
  val SignalVerifiedDark = Color(0xFF38D399)
  val SignalVerifiedLight = Color(0xFF137A52)
  val SignalWarningDark = Color(0xFFEAB308)
  val SignalWarningLight = Color(0xFF9A6700)
  val SignalBlockedDark = Color(0xFFEF4444)
  val SignalBlockedLight = Color(0xFFB91C1C)

  // Backwards-compatible aliases
  val SignalVerified = SignalVerifiedDark
  val SignalWarning = SignalWarningDark
  val SignalBlocked = SignalBlockedDark
}

@Immutable
data class SonicShieldVisualTokens(
  val isDark: Boolean,
  val stageBackground: Color,
  val surfaceCard: Color,
  val surfaceElevated: Color,
  val hairlineBorder: Color,
  val hairlineBorderStrong: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val accentPrimary: Color,
  val onAccentPrimary: Color,
  val chartWell: Color,
  val statusVerified: Color,
  val statusWarning: Color,
  val statusBlocked: Color,
)

val DarkVisualTokens =
  SonicShieldVisualTokens(
    isDark = true,
    stageBackground = StitchPalette.RichBlack,
    surfaceCard = StitchPalette.BasaltSurface.copy(alpha = 0.86f),
    surfaceElevated = StitchPalette.GraphiteElevated.copy(alpha = 0.94f),
    hairlineBorder = StitchPalette.StoneBorder,
    hairlineBorderStrong = StitchPalette.StoneBorderBright,
    textPrimary = StitchPalette.PaperWhite,
    textSecondary = StitchPalette.PaperWhiteSoft,
    textMuted = StitchPalette.AshGrey,
    accentPrimary = StitchPalette.PaperWhite,
    onAccentPrimary = StitchPalette.InkOnPaper,
    chartWell = StitchPalette.RichBlack.copy(alpha = 0.88f),
    statusVerified = StitchPalette.SignalVerifiedDark,
    statusWarning = StitchPalette.SignalWarningDark,
    statusBlocked = StitchPalette.SignalBlockedDark,
  )

val LightVisualTokens =
  SonicShieldVisualTokens(
    isDark = false,
    stageBackground = StitchPalette.PaperCanvas,
    surfaceCard = StitchPalette.PaperElevated.copy(alpha = 0.90f),
    surfaceElevated = StitchPalette.PaperSurface.copy(alpha = 0.95f),
    hairlineBorder = StitchPalette.PaperBorder,
    hairlineBorderStrong = StitchPalette.PaperBorderStrong,
    textPrimary = StitchPalette.CharcoalInk,
    textSecondary = StitchPalette.CharcoalSoft,
    textMuted = StitchPalette.CharcoalMuted,
    accentPrimary = StitchPalette.CharcoalInk,
    onAccentPrimary = StitchPalette.PaperCanvas,
    chartWell = StitchPalette.PaperSurface.copy(alpha = 0.92f),
    statusVerified = StitchPalette.SignalVerifiedLight,
    statusWarning = StitchPalette.SignalWarningLight,
    statusBlocked = StitchPalette.SignalBlockedLight,
  )

val LocalSonicShieldTokens = staticCompositionLocalOf { DarkVisualTokens }
