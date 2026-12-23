package com.smartstore.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.smartstore.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val NavyHeroStart = Color(0xFF0C182D)
val NavyHeroEnd = Color(0xFF1A345C)
val CyanAccent = Color(0xFF22D3EE)
val BluePrimary = Color(0xFF2563EB)
val EmeraldProfit = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val RoseAlert = Color(0xFFEF4444)

@Immutable
data class SmartStoreSemanticColors(
    val archiveBg: Color,
    val archiveIcon: Color,
    val archiveFg: Color,
    val successFg: Color,
    val successBg: Color,
    val warnFg: Color,
    val warnBg: Color,
    val dangerFg: Color,
    val dangerBg: Color,
    val cardBorder: Color,
    val subtleSurface: Color
)

private val LightSemanticColors = SmartStoreSemanticColors(
    archiveBg = Color(0xFFFFF6DC),
    archiveIcon = Color(0xFFA16207),
    archiveFg = Color(0xFF713F12),
    successFg = Color(0xFF047857),
    successBg = EmeraldProfit.copy(alpha = 0.12f),
    warnFg = Color(0xFFB45309),
    warnBg = AmberWarn.copy(alpha = 0.14f),
    dangerFg = Color(0xFFDC2626),
    dangerBg = RoseAlert.copy(alpha = 0.11f),
    cardBorder = Color(0xFFE2E8F0),
    subtleSurface = Color(0xFFF8FAFC)
)

private val DarkSemanticColors = SmartStoreSemanticColors(
    archiveBg = Color(0xFF33270E),
    archiveIcon = Color(0xFFFBBF24),
    archiveFg = Color(0xFFFDE68A),
    successFg = Color(0xFF34D399),
    successBg = Color(0xFF10B981).copy(alpha = 0.16f),
    warnFg = Color(0xFFFBBF24),
    warnBg = Color(0xFFF59E0B).copy(alpha = 0.16f),
    dangerFg = Color(0xFFF87171),
    dangerBg = Color(0xFFEF4444).copy(alpha = 0.16f),
    cardBorder = Color(0xFF1E2D4A),
    subtleSurface = Color(0xFF132038)
)

val LocalSmartStoreColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColors = lightColorScheme(
    primary = BluePrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF164E63),
    tertiary = EmeraldProfit,
    onTertiary = Color.White,
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0B1220),
    surface = Color.White,
    onSurface = Color(0xFF0B1220),
    surfaceVariant = Color(0xFFE8EEF6),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = RoseAlert
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF081020),
    primaryContainer = Color(0xFF1B3568),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = CyanAccent,
    onSecondary = Color(0xFF062C42),
    secondaryContainer = Color(0xFF124659),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF053E2E),
    background = Color(0xFF080E1A),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF10192B),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF18253E),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF2B3B5A),
    outlineVariant = Color(0xFF1E2D4A),
    error = Color(0xFFF87171)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// Bundled Noto Kufi Arabic keeps Arabic & Latin UI crisp and works 100% offline.
val AppFontFamily = FontFamily(
    Font(R.font.noto_kufi_arabic_regular, FontWeight.Normal),
    Font(R.font.noto_kufi_arabic_regular, FontWeight.Medium),
    Font(R.font.noto_kufi_arabic_bold, FontWeight.SemiBold),
    Font(R.font.noto_kufi_arabic_bold, FontWeight.Bold),
    Font(R.font.noto_kufi_arabic_bold, FontWeight.ExtraBold)
)

// Tuned sizes & line heights for Noto Kufi Arabic to prevent wrapping/clipping across menus.
private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 25.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum",
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 17.5.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 14.5.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    ),
    titleSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun SmartStoreTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalSmartStoreColors provides semantic) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
