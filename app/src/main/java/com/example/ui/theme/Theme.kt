package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.example.calibration.ThemePreference
import com.example.uicomponents.DarkVisualTokens
import com.example.uicomponents.LightVisualTokens
import com.example.uicomponents.LocalSonicShieldTokens
import com.example.uicomponents.StitchPalette

private val SonicShieldDarkColorScheme =
  darkColorScheme(
    primary = StitchPalette.PaperWhite,
    onPrimary = StitchPalette.InkOnPaper,
    primaryContainer = StitchPalette.GraphiteElevated,
    onPrimaryContainer = StitchPalette.PaperWhite,
    secondary = StitchPalette.AshGrey,
    onSecondary = StitchPalette.InkOnPaper,
    secondaryContainer = StitchPalette.BasaltSurface,
    onSecondaryContainer = StitchPalette.PaperWhiteSoft,
    tertiary = StitchPalette.SignalVerifiedDark,
    onTertiary = StitchPalette.InkOnPaper,
    background = StitchPalette.RichBlack,
    onBackground = StitchPalette.PaperWhite,
    surface = StitchPalette.BasaltSurface,
    onSurface = StitchPalette.PaperWhite,
    surfaceVariant = StitchPalette.GraphiteElevated,
    onSurfaceVariant = StitchPalette.AshGrey,
    outline = StitchPalette.StoneBorder,
    outlineVariant = StitchPalette.StoneBorderBright,
    error = StitchPalette.SignalBlockedDark,
    onError = StitchPalette.PaperWhite,
  )

private val SonicShieldLightColorScheme =
  lightColorScheme(
    primary = StitchPalette.CharcoalInk,
    onPrimary = StitchPalette.PaperCanvas,
    primaryContainer = StitchPalette.PaperSurface,
    onPrimaryContainer = StitchPalette.CharcoalInk,
    secondary = StitchPalette.CharcoalMuted,
    onSecondary = StitchPalette.PaperCanvas,
    secondaryContainer = StitchPalette.PaperElevated,
    onSecondaryContainer = StitchPalette.CharcoalSoft,
    tertiary = StitchPalette.SignalVerifiedLight,
    onTertiary = StitchPalette.PaperCanvas,
    background = StitchPalette.PaperCanvas,
    onBackground = StitchPalette.CharcoalInk,
    surface = StitchPalette.PaperElevated,
    onSurface = StitchPalette.CharcoalInk,
    surfaceVariant = StitchPalette.PaperSurface,
    onSurfaceVariant = StitchPalette.CharcoalMuted,
    outline = StitchPalette.PaperBorder,
    outlineVariant = StitchPalette.PaperBorderStrong,
    error = StitchPalette.SignalBlockedLight,
    onError = StitchPalette.PaperCanvas,
  )

@Composable
fun SonicShieldTheme(
  themePreference: ThemePreference = ThemePreference.DARK,
  content: @Composable () -> Unit,
) {
  val systemDark = isSystemInDarkTheme()
  val isDark =
    when (themePreference) {
      ThemePreference.SYSTEM -> systemDark
      ThemePreference.DARK -> true
      ThemePreference.LIGHT -> false
    }

  val colorScheme = if (isDark) SonicShieldDarkColorScheme else SonicShieldLightColorScheme
  val visualTokens = if (isDark) DarkVisualTokens else LightVisualTokens

  CompositionLocalProvider(LocalSonicShieldTokens provides visualTokens) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      content = content,
    )
  }
}
