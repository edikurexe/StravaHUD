package com.stravahud.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDeep = Color(0xFF0B0E14)
val BgSurface = Color(0xFF141923)
val BgCard = Color(0xFF1C2331)
val BgCardBorder = Color(0xFF2B3548)
val StravaOrange = Color(0xFFFC4C02)
val InstaCyan = Color(0xFF00E5FF)
val TextPrimary = Color(0xFFF3F6FB)
val TextSecondary = Color(0xFF9AA7BD)

private val StravaHudColorScheme = darkColorScheme(
    primary = StravaOrange,
    onPrimary = Color.White,
    secondary = InstaCyan,
    onSecondary = Color(0xFF051318),
    background = BgDeep,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgCard,
    onSurfaceVariant = TextSecondary,
    outline = BgCardBorder,
    error = Color(0xFFFF453A),
    onError = Color.White
)

@Composable
fun StravaHudTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StravaHudColorScheme,
        content = content
    )
}
