package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.GiftTerm
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.stringsFor

private val FunColLightColors = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = DeepTealContainer,
    onPrimaryContainer = OnDeepTealContainer,
    secondary = Marigold,
    onSecondary = Color.White,
    secondaryContainer = MarigoldContainer,
    onSecondaryContainer = OnMarigoldContainer,
    tertiary = EmeraldSuccess,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = DeepTealDark,
    background = WarmIvory,
    onBackground = InkPrimary,
    surface = ParchmentWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftSand,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ParchmentWhite,
    surfaceContainerLow = WarmIvory,
    surfaceContainer = SoftSand,
    surfaceContainerHigh = WarmSandContainer,
    outline = SandOutline,
    outlineVariant = SandOutlineVariant,
    error = TerracottaError,
    onError = Color.White,
    errorContainer = TerracottaContainer,
    onErrorContainer = Color(0xFF5A150E)
)

private val FunColDarkColors = darkColorScheme(
    primary = BrightTeal,
    onPrimary = DeepTealDark,
    primaryContainer = DarkTealContainer,
    onPrimaryContainer = DeepTealContainer,
    secondary = MarigoldLight,
    onSecondary = Color(0xFF3A2100),
    secondaryContainer = DarkMarigoldContainer,
    onSecondaryContainer = MarigoldContainer,
    tertiary = Color(0xFF6CD6A4),
    onTertiary = Color(0xFF043822),
    tertiaryContainer = Color(0xFF0F4A33),
    onTertiaryContainer = EmeraldContainer,
    background = DarkSurface,
    onBackground = DarkInk,
    surface = DarkCard,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkOutline,
    outlineVariant = Color(0xFF213535),
    error = Color(0xFFF28B82),
    onError = Color(0xFF5A150E),
    errorContainer = Color(0xFF5F1F18),
    onErrorContainer = TerracottaContainer
)

val FunColShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FunColTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    language: AppLanguage = AppLanguage.ENGLISH,
    giftTerm: GiftTerm = GiftTerm.GIFTS_RECEIVED,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FunColDarkColors else FunColLightColors
    val strings = stringsFor(language, giftTerm)
    CompositionLocalProvider(LocalStrings provides strings) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = funColTypography(useTamilPrimary = language == AppLanguage.TAMIL),
            shapes = FunColShapes,
            content = content
        )
    }
}
