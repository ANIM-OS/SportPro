package dev.dreamteam.sportpro.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = SportOrange,
    primaryContainer = Color(0xFF392417),
    onPrimaryContainer = Color(0xFFFFD6BA),
    secondary = SportOrangeLight,
    secondaryContainer = Color(0xFF33251B),
    onSecondaryContainer = Color(0xFFFFD6BA),
    tertiary = SportOrange,
    tertiaryContainer = Color(0xFF3B2B1E),
    onTertiaryContainer = Color(0xFFFFD6BA),
    background = DarkBackground,
    surface = DarkSurface,
    surfaceVariant = DarkBorder,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFF9A9CA2)
)

private val LightColorScheme = lightColorScheme(
    primary = SportOrangeLight,
    primaryContainer = Color(0xFFFFE8D9),
    onPrimaryContainer = Color(0xFF642800),
    secondary = SportOrange,
    secondaryContainer = Color(0xFFFFF0E5),
    onSecondaryContainer = Color(0xFF642800),
    tertiary = SportOrangeLight,
    tertiaryContainer = Color(0xFFFFEAD9),
    onTertiaryContainer = Color(0xFF642800),
    background = LightBackground,
    surface = LightSurface,
    surfaceVariant = LightBorder,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = LightText,
    onSurface = LightText,
    onSurfaceVariant = Color(0xFF64748B)
)

@Composable
fun SportProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
