package com.tiktuz.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val TiktuzBg = Color(0xFF0E0F14)
val TiktuzSurface = Color(0xFF171923)
val TiktuzSurfaceVariant = Color(0xFF222638)
val TiktuzAccent = Color(0xFFFF6B57)
val TiktuzGold = Color(0xFFFFD166)
val TiktuzMint = Color(0xFF38D9A9)
val TiktuzTextPrimary = Color(0xFFF4F6FA)
val TiktuzTextSecondary = Color(0xFF9EA6BA)

private val TiktuzDarkColorScheme = darkColorScheme(
    primary = TiktuzAccent,
    onPrimary = Color(0xFF1A0805),
    primaryContainer = Color(0xFF47201B),
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = TiktuzGold,
    onSecondary = Color(0xFF1F1600),
    secondaryContainer = Color(0xFF3B3014),
    onSecondaryContainer = Color(0xFFFFEAB5),
    tertiary = TiktuzMint,
    onTertiary = Color(0xFF002117),
    background = TiktuzBg,
    onBackground = TiktuzTextPrimary,
    surface = TiktuzSurface,
    onSurface = TiktuzTextPrimary,
    surfaceVariant = TiktuzSurfaceVariant,
    onSurfaceVariant = TiktuzTextSecondary,
    outline = Color(0xFF343950),
    error = Color(0xFFFF6E7A),
    onError = Color(0xFF280005)
)

private val TiktuzTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun TiktuzTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TiktuzDarkColorScheme,
        typography = TiktuzTypography,
        content = content
    )
}
