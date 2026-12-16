package com.lifeos.app.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

object LifeColors {
    val Text = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFFA3B0C2)
    val TextFaint = Color(0xFF8C98AB)
    val Glass = Color(0x0FFFFFFF)
    val GlassStrong = Color(0xB8080C14)
    val GlassBorder = Color(0x24FFFFFF)
    val OnAccent = Color(0xFF071018)
    val Danger = Color(0xFFF87171)
    val Warning = Color(0xFFFCD34D)
    val Success = Color(0xFF4ADE80)
}

val LocalProfession = staticCompositionLocalOf { Profession.Doctor }

@Composable
fun LifeOsTheme(profession: Profession, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = profession.accent,
        onPrimary = LifeColors.OnAccent,
        secondary = profession.accent2,
        background = profession.base,
        surface = profession.base,
        onBackground = LifeColors.Text,
        onSurface = LifeColors.Text,
        error = LifeColors.Danger,
    )
    CompositionLocalProvider(LocalProfession provides profession) {
        MaterialTheme(colorScheme = scheme, typography = LifeTypography, content = content)
    }
}
