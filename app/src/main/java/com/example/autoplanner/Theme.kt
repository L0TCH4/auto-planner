package com.example.autoplanner

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 森をイメージした配色。集中=グリーン、休憩=あたたかいアンバー
private val LightColors = lightColorScheme(
    primary = Color(0xFF2F7D5B), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBDD), onPrimaryContainer = Color(0xFF00382A),
    secondary = Color(0xFF55776A), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8EADF), onSecondaryContainer = Color(0xFF12281F),
    tertiary = Color(0xFFB7791F), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE8C4), onTertiaryContainer = Color(0xFF3A2500),
    background = Color(0xFFEEF4EF), onBackground = Color(0xFF171D1A),
    surface = Color(0xFFEEF4EF), onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFD9E3DC), onSurfaceVariant = Color(0xFF404944),
    outline = Color(0xFF707974), outlineVariant = Color(0xFFBFC9C2),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F9F5),
    surfaceContainer = Color(0xFFE8F0EA), surfaceContainerHigh = Color(0xFFE2EBE4),
    surfaceContainerHighest = Color(0xFFFFFFFF), // カードの色
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD4B0), onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF1B4D39), onPrimaryContainer = Color(0xFFCDEBDD),
    secondary = Color(0xFFB1CCBD), onSecondary = Color(0xFF1C352B),
    secondaryContainer = Color(0xFF334A3F), onSecondaryContainer = Color(0xFFD8EADF),
    tertiary = Color(0xFFF0BE7A), onTertiary = Color(0xFF442B00),
    tertiaryContainer = Color(0xFF4F3708), onTertiaryContainer = Color(0xFFFFE8C4),
    background = Color(0xFF0F1512), onBackground = Color(0xFFDFE4DF),
    surface = Color(0xFF0F1512), onSurface = Color(0xFFDFE4DF),
    surfaceVariant = Color(0xFF3B4540), onSurfaceVariant = Color(0xFFBFC9C2),
    outline = Color(0xFF8A938D), outlineVariant = Color(0xFF404944),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = Color(0xFF0A0F0D), surfaceContainerLow = Color(0xFF151B18),
    surfaceContainer = Color(0xFF1A211E), surfaceContainerHigh = Color(0xFF242B28),
    surfaceContainerHighest = Color(0xFF1D2521), // カードの色
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
)

@Composable
fun AutoPlannerTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}
