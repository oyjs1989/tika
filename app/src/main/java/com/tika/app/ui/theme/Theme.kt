package com.tika.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val HeroStart = Color(0xFF1C5A43)
val HeroEnd = Color(0xFF0F3628)
val HeroCream = Color(0xFFF7EEDC)
val HeroAmber = Color(0xFFE3A25B)
val DeckPalette = listOf(
    Color(0xFF1F5F4A),
    Color(0xFFAD5E2C),
    Color(0xFF385D8A),
    Color(0xFF735184),
    Color(0xFF8A641D),
    Color(0xFF2E6E78)
)

/** 牌组首字头像上的暖白字色，与 DeckPalette 搭配；单一定义点，避免色值散落。 */
val DeckInitialText = Color(0xFFFBF3E3)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1E5B45),
    onPrimary = Color(0xFFF7F5EF),
    primaryContainer = Color(0xFFCDEADB),
    onPrimaryContainer = Color(0xFF0A2E21),
    inversePrimary = Color(0xFF95D5B7),
    secondary = Color(0xFFA9592A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFADDC5),
    onSecondaryContainer = Color(0xFF3B1F0B),
    tertiary = Color(0xFF385D8A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6E4F7),
    onTertiaryContainer = Color(0xFF122A44),
    background = Color(0xFFF6F2E9),
    onBackground = Color(0xFF1B2620),
    surface = Color(0xFFFFFDF8),
    onSurface = Color(0xFF1B2620),
    surfaceVariant = Color(0xFFEDE6D8),
    onSurfaceVariant = Color(0xFF59615B),
    surfaceTint = Color(0xFF1E5B45),
    inverseSurface = Color(0xFF2A352F),
    inverseOnSurface = Color(0xFFF0F1EA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFFC7C0B2),
    outlineVariant = Color(0xFFE2DBCE),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFBF4),
    surfaceContainer = Color(0xFFF3EEE4),
    surfaceContainerHigh = Color(0xFFEDE8DD),
    surfaceContainerHighest = Color(0xFFE7E2D6),
    surfaceContainerLow = Color(0xFFFBF8F1),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE3DED3)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93D5B6),
    onPrimary = Color(0xFF0A3224),
    primaryContainer = Color(0xFF174633),
    onPrimaryContainer = Color(0xFFC9F0DD),
    inversePrimary = Color(0xFF1E5B45),
    secondary = Color(0xFFF0B27A),
    onSecondary = Color(0xFF4A260D),
    secondaryContainer = Color(0xFF5B3A1F),
    onSecondaryContainer = Color(0xFFFFDCC1),
    tertiary = Color(0xFFA9C8F0),
    onTertiary = Color(0xFF15324F),
    tertiaryContainer = Color(0xFF22415F),
    onTertiaryContainer = Color(0xFFD6E4F7),
    background = Color(0xFF101713),
    onBackground = Color(0xFFE2E9E3),
    surface = Color(0xFF17211C),
    onSurface = Color(0xFFE2E9E3),
    surfaceVariant = Color(0xFF26312A),
    onSurfaceVariant = Color(0xFFB8C4BC),
    surfaceTint = Color(0xFF93D5B6),
    inverseSurface = Color(0xFFE2E9E3),
    inverseOnSurface = Color(0xFF1A241F),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF89938C),
    outlineVariant = Color(0xFF3A463F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2B3832),
    surfaceContainer = Color(0xFF1B2520),
    surfaceContainerHigh = Color(0xFF242F2A),
    surfaceContainerHighest = Color(0xFF2D3A34),
    surfaceContainerLow = Color(0xFF141D19),
    surfaceContainerLowest = Color(0xFF0C1310),
    surfaceDim = Color(0xFF0C1210)
)

private val TikaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 54.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1.5).sp
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1).sp
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 34.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)

private val TikaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TikaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = TikaTypography,
        shapes = TikaShapes,
        content = content
    )
}
