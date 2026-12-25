package com.mattlabs.planlab.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The app's colors: a rose accent to match the icon, and yellow for the check-in. */
@Immutable
data class Tokens(
    val bg: Color, val surface: Color, val sunk: Color, val fg: Color, val muted: Color, val line: Color,
    val accent: Color, val onAccent: Color, val warn: Color, val warnSoft: Color, val top: Color, val steps: Color, val sleep: Color, val dark: Boolean,
)

val LightTokens = Tokens(
    bg = Color(0xFFF2F5F9), surface = Color.White, sunk = Color(0xFFE8EDF3), fg = Color(0xFF0E1620), muted = Color(0xFF5B6979), line = Color(0xFFD9E1EA),
    accent = Color(0xFFC4203F), onAccent = Color.White, warn = Color(0xFFB83A0A), warnSoft = Color(0xFFFDE4D3), top = Color(0xFFFFC93C), steps = Color(0xFF0F7F8C), sleep = Color(0xFF5B4FC4), dark = false,
)
val DarkTokens = Tokens(
    bg = Color(0xFF0B1016), surface = Color(0xFF141B23), sunk = Color(0xFF1B242E), fg = Color(0xFFE8EDF3), muted = Color(0xFF93A2B2), line = Color(0xFF25303D),
    accent = Color(0xFFFF8095), onAccent = Color(0xFF2B0610), warn = Color(0xFFFF8A4C), warnSoft = Color(0xFF4A2512), top = Color(0xFF3D2F06), steps = Color(0xFF4FC7D3), sleep = Color(0xFFA79BFF), dark = true,
)

val LocalTokens = staticCompositionLocalOf { LightTokens }

private val Round = FontFamily.SansSerif
private val Type = Typography(
    displaySmall = TextStyle(fontFamily = Round, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Round, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Round, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.6.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp),
)

@Composable
fun PlanTheme(content: @Composable () -> Unit) {
    val t = if (isSystemInDarkTheme()) DarkTokens else LightTokens
    val scheme = if (t.dark) darkColorScheme(primary = t.accent, onPrimary = t.onAccent, background = t.bg, surface = t.surface, onSurface = t.fg, onBackground = t.fg, surfaceVariant = t.sunk, outline = t.line)
    else lightColorScheme(primary = t.accent, onPrimary = t.onAccent, background = t.bg, surface = t.surface, onSurface = t.fg, onBackground = t.fg, surfaceVariant = t.sunk, outline = t.line)
    CompositionLocalProvider(LocalTokens provides t) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
