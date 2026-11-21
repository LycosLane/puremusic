package com.lycoslane.puremusic.ui.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.lycoslane.puremusic.R

enum class PureAccent(
    val id: String,
    @StringRes val labelRes: Int,
    val lightPrimary: Color,
    val darkPrimary: Color,
    val lightSecondary: Color,
    val darkSecondary: Color
) {
    VIOLET(
        id = "violet",
        labelRes = R.string.accent_violet,
        lightPrimary = Color(0xFF6445A6),
        darkPrimary = Color(0xFFCBB2FF),
        lightSecondary = Color(0xFF625878),
        darkSecondary = Color(0xFFC4B8DF)
    ),
    CORAL(
        id = "coral",
        labelRes = R.string.accent_coral,
        lightPrimary = Color(0xFFA63648),
        darkPrimary = Color(0xFFFF94A4),
        lightSecondary = Color(0xFF76565B),
        darkSecondary = Color(0xFFDFB4BC)
    ),
    TEAL(
        id = "teal",
        labelRes = R.string.accent_teal,
        lightPrimary = Color(0xFF006874),
        darkPrimary = Color(0xFF4FD8EB),
        lightSecondary = Color(0xFF4A6267),
        darkSecondary = Color(0xFFA6CAD1)
    ),
    AMBER(
        id = "amber",
        labelRes = R.string.accent_amber,
        lightPrimary = Color(0xFF965114),
        darkPrimary = Color(0xFFFFB973),
        lightSecondary = Color(0xFF735A43),
        darkSecondary = Color(0xFFDFBE9E)
    ),
    INDIGO(
        id = "indigo",
        labelRes = R.string.accent_indigo,
        lightPrimary = Color(0xFF2B59A8),
        darkPrimary = Color(0xFF9BB9FF),
        lightSecondary = Color(0xFF50607B),
        darkSecondary = Color(0xFFB3C3DF)
    ),
    GREEN(
        id = "green",
        labelRes = R.string.accent_green,
        lightPrimary = Color(0xFF256B49),
        darkPrimary = Color(0xFF77D9A2),
        lightSecondary = Color(0xFF4B6556),
        darkSecondary = Color(0xFFA8CBB7)
    );

    companion object {
        fun fromId(id: String): PureAccent = entries.firstOrNull { it.id == id } ?: VIOLET
    }
}

private fun buildLightColorScheme(accent: PureAccent): ColorScheme {
    val p = accent.lightPrimary
    val s = accent.lightSecondary
    return lightColorScheme(
        primary = p,
        onPrimary = Color.White,
        primaryContainer = lerp(Color.White, p, 0.16f),
        onPrimaryContainer = lerp(p, Color.Black, 0.45f),
        secondary = s,
        onSecondary = Color.White,
        background = lerp(Color(0xFFFAF9F6), p, 0.025f),
        onBackground = Color(0xFF161A1C),
        surface = lerp(Color.White, p, 0.012f),
        onSurface = Color(0xFF161A1C)
    )
}

private fun buildDarkColorScheme(accent: PureAccent): ColorScheme {
    val p = accent.darkPrimary
    val s = accent.darkSecondary
    return darkColorScheme(
        primary = p,
        onPrimary = Color(0xFF1A1228),
        primaryContainer = lerp(Color(0xFF121417), p, 0.22f),
        onPrimaryContainer = Color.White,
        secondary = s,
        onSecondary = Color(0xFF1A1228),
        background = Color(0xFF101214),
        onBackground = Color(0xFFECEFF1),
        surface = Color(0xFF171A1E),
        onSurface = Color(0xFFECEFF1)
    )
}

@Composable
fun PureMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: PureAccent = PureAccent.VIOLET,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) buildDarkColorScheme(accent) else buildLightColorScheme(accent)
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
