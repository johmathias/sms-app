package com.johmathias.sms

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density

/** The app's colors. Plain solid colors, black/white/silver, like the design. */
class Pal(
    val dark: Boolean,
    val bg: Color,
    val fg: Color,
    val sub: Color,
    val card: Color,
    val track: Color,
    val sentBg: Color,
    val sentFg: Color,
    val accentBg: Color,
    val accentFg: Color,
    val danger: Color,
)

private val DarkPal = Pal(
    dark = true,
    bg = Color(0xFF000000),
    fg = Color(0xFFFFFFFF),
    sub = Color(0xFFC4C4CB),
    card = Color(0xFF101012),
    track = Color(0x1AFFFFFF),
    sentBg = Color(0xFFF2F2F5),
    sentFg = Color(0xFF0D0D0F),
    accentBg = Color(0xFFF2F2F5),
    accentFg = Color(0xFF0D0D0F),
    danger = Color(0xFFE5392D),
)

private val LightPal = Pal(
    dark = false,
    bg = Color(0xFFECECEE),
    fg = Color(0xFF0D0D0F),
    sub = Color(0xFF4A4A52),
    card = Color(0xFFFFFFFF),
    track = Color(0x12000000),
    sentBg = Color(0xFFD4D4D9),
    sentFg = Color(0xFF0D0D0F),
    accentBg = Color(0xFF111114),
    accentFg = Color(0xFFFFFFFF),
    danger = Color(0xFFE5392D),
)

val LocalPal = staticCompositionLocalOf { DarkPal }
val LocalAnim = staticCompositionLocalOf { true }
val LocalFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

private fun fontOf(name: String): FontFamily = when (name) {
    "rounded" -> try {
        FontFamily(android.graphics.Typeface.create("sans-serif-rounded", android.graphics.Typeface.NORMAL))
    } catch (e: Exception) {
        FontFamily.Default
    }
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    else -> FontFamily.Default
}

fun uiFactor(v: String): Float = when (v) {
    "70" -> 0.70f
    "80" -> 0.80f
    "90" -> 0.90f
    "110" -> 1.10f
    "120" -> 1.20f
    else -> 1f
}

@Composable
fun SmsTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val sys = isSystemInDarkTheme()
    val dark = when (prefs.theme.value) {
        "dark" -> true
        "light" -> false
        else -> sys
    }
    val pal = if (dark) DarkPal else LightPal
    val base = LocalDensity.current
    val scale = when (prefs.textSize.value) {
        "small" -> 0.88f
        "default" -> 1f
        "large" -> 1.15f
        "largest" -> 1.3f
        else -> base.fontScale
    }
    CompositionLocalProvider(
        LocalPal provides pal,
        LocalAnim provides prefs.anim.value,
        LocalFont provides fontOf(prefs.font.value),
        LocalDensity provides Density(base.density * uiFactor(prefs.uiScale.value), scale),
    ) {
        MaterialTheme { content() }
    }
}

fun isDarkChoice(prefs: Prefs, system: Boolean): Boolean = when (prefs.theme.value) {
    "dark" -> true
    "light" -> false
    else -> system
}
