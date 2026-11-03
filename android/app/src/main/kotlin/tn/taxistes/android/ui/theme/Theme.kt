package tn.taxistes.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Colours from `mockups/_shared/tokens.md`. */
object Tokens {
    val Taxi = Color(0xFFFFC727)
    val Ink = Color(0xFF1B1F2A)
    /** About 7:1 on [Background], like the web `--muted` and iOS `secondary` (the iOS audit wants more than 4.5:1). */
    val Muted = Color(0xFF4B5563)
    val Background = Color(0xFFF5F6F8)
    val Border = Color(0xFFE5E7EB)
    val Success = Color(0xFF16A34A)
    val Warning = Color(0xFFD97706)
    val Danger = Color(0xFFDC2626)
    /** Danger as text on the grey background: #DC2626 gives 4.47:1 there, this 6.4:1. */
    val DangerText = Color(0xFFB91C1C)
    /** Praise for a good taxi; white text on it and it on white: 5.9:1. */
    val Good = Color(0xFF0369A1)
    val Severity = listOf(Color(0xFF22C55E), Color(0xFF84CC16), Color(0xFFF59E0B), Color(0xFFF97316), Color(0xFFDC2626))
    val SeverityHex = listOf("#22C55E", "#84CC16", "#F59E0B", "#F97316", "#DC2626")

    fun severity(level: Int?): Color = Severity[((level ?: 3) - 1).coerceIn(0, 4)]

    /**
     * The same hue dark enough for text on a light tint of it (badges, chips): green, orange and red themselves
     * stay below 4.5:1 there.
     */
    fun textOn(color: Color): Color = when (color) {
        Success -> Color(0xFF15803D)
        Warning -> Color(0xFF92400E)
        Danger -> Color(0xFFB91C1C)
        else -> color
    }
}

private val Light = lightColorScheme(
    // ink, not yellow: text and outlined buttons use `primary`, and yellow on white is unreadable.
    // Main actions are yellow through taxiButton().
    primary = Tokens.Ink,
    onPrimary = Color.White,
    primaryContainer = Tokens.Taxi,
    onPrimaryContainer = Tokens.Ink,
    secondary = Tokens.Ink,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF1C2),
    onSecondaryContainer = Tokens.Ink,
    background = Tokens.Background,
    onBackground = Tokens.Ink,
    surface = Color.White,
    onSurface = Tokens.Ink,
    onSurfaceVariant = Tokens.Muted,
    // neutral greys instead of Material's lavender defaults (navigation bar, sheets, menus)
    surfaceVariant = Color(0xFFEEF0F3),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainer = Color(0xFFF2F3F5),
    surfaceContainerHigh = Color(0xFFECEEF1),
    surfaceContainerHighest = Color(0xFFE6E8EC),
    outline = Tokens.Border,
    error = Tokens.Danger,
)

private val Dark = darkColorScheme(
    primary = Tokens.Taxi,
    onPrimary = Tokens.Ink,
    primaryContainer = Tokens.Taxi,
    onPrimaryContainer = Tokens.Ink,
    secondary = Color(0xFFE5E7EB),
    background = Color(0xFF111318),
    surface = Color(0xFF1B1F2A),
    error = Color(0xFFF87171),
)

@Composable
fun TaxistesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp),
        ),
        content = content,
    )
}

/** The yellow call-to-action of the mockups. */
@Composable
fun taxiButton() = ButtonDefaults.buttonColors(containerColor = Tokens.Taxi, contentColor = Tokens.Ink)
