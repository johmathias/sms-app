package com.johmathias.sms

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
    card = Color(0xFF161618),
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

@Composable
fun SmsTheme(content: @Composable () -> Unit) {
    val pal = if (isSystemInDarkTheme()) DarkPal else LightPal
    CompositionLocalProvider(LocalPal provides pal) {
        MaterialTheme { content() }
    }
}
