package com.travelinterpreter.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// High-contrast accessible color palette tailored for bright outdoor travel & low-light environments
private val LightHighContrastColorScheme = lightColorScheme(
    primary = Color(0xFF074775),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF03233C),
    secondary = Color(0xFF085B4A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC9F5EA),
    onSecondaryContainer = Color(0xFF022B22),
    tertiary = Color(0xFF6B3B00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE1C2),
    onTertiaryContainer = Color(0xFF2B1500),
    error = Color(0xFFA81515),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF3B0000),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF101418),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101418),
    surfaceVariant = Color(0xFFE5EAF0),
    onSurfaceVariant = Color(0xFF2A323B),
    outline = Color(0xFF4B5663)
)

private val DarkHighContrastColorScheme = darkColorScheme(
    primary = Color(0xFF8CC8FF),
    onPrimary = Color(0xFF002744),
    primaryContainer = Color(0xFF0B4A78),
    onPrimaryContainer = Color(0xFFE8F3FF),
    secondary = Color(0xFF77E8CD),
    onSecondary = Color(0xFF002E24),
    secondaryContainer = Color(0xFF075243),
    onSecondaryContainer = Color(0xFFDDFBF3),
    tertiary = Color(0xFFFFB870),
    onTertiary = Color(0xFF3F2000),
    tertiaryContainer = Color(0xFF5D3200),
    onTertiaryContainer = Color(0xFFFFE5CC),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF560000),
    errorContainer = Color(0xFF7D1010),
    onErrorContainer = Color(0xFFFFECEA),
    background = Color(0xFF0E1318),
    onBackground = Color(0xFFF0F4F8),
    surface = Color(0xFF161C22),
    onSurface = Color(0xFFF0F4F8),
    surfaceVariant = Color(0xFF232C35),
    onSurfaceVariant = Color(0xFFD4DDE6),
    outline = Color(0xFF8D9AA8)
)

private val TravelTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    )
)

@Composable
fun TravelInterpreterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        DarkHighContrastColorScheme
    } else {
        LightHighContrastColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TravelTypography,
        content = content
    )
}
