package com.sprvnp.hnreader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sprvnp.hnreader.R
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.data.Theme

private val OrangeLight = lightColorScheme(
    primary = Color(0xFFF2AC57), onPrimary = Color(0xFF261300),
    primaryContainer = Color(0xFFFDDDBD), onPrimaryContainer = Color(0xFF2B1700), inversePrimary = Color(0xFFF6AD53),
    secondary = Color(0xFF5F5E62), onSecondary = Color.White, secondaryContainer = Color(0xFFFDDDBD), onSecondaryContainer = Color(0xFF2B1700),
    tertiary = Color(0xFF5052BA), onTertiary = Color.White, tertiaryContainer = Color(0xFFE1DFFF), onTertiaryContainer = Color(0xFF08006C),
    background = Color(0xFFFCF8FD), onBackground = Color(0xFF1C1B1F), surface = Color(0xFFFCF8FD), onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE5E1E6), onSurfaceVariant = Color(0xFF54535A), surfaceTint = Color(0xFF875300),
    inverseSurface = Color(0xFF313034), inverseOnSurface = Color(0xFFF3EFF4), outline = Color(0xFF78767A), outlineVariant = Color(0xFFC8C5CA),
    surfaceBright = Color(0xFFFCF8FD), surfaceDim = Color(0xFFDCD9DE), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F2F7),
    surfaceContainer = Color(0xFFF0EDF1), surfaceContainerHigh = Color(0xFFEBE7EC), surfaceContainerHighest = Color(0xFFE2DEE4),
)
private val OrangeDark = darkColorScheme(
    primary = Color(0xFFF2AC57), onPrimary = Color(0xFF261300),
    primaryContainer = Color(0xFF4B2E07), onPrimaryContainer = Color(0xFFFADEC2), inversePrimary = Color(0xFF875300),
    secondary = Color(0xFFC8C5CA), onSecondary = Color(0xFF313034), secondaryContainer = Color(0xFF4B2E07), onSecondaryContainer = Color(0xFFFADEC2),
    tertiary = Color(0xFFC1C1FF), onTertiary = Color(0xFF1F1D8A), tertiaryContainer = Color(0xFF292892), onTertiaryContainer = Color(0xFFE1DFFF),
    background = Color(0xFF131316), onBackground = Color(0xFFEBE7EC), surface = Color(0xFF131316), onSurface = Color(0xFFEBE7EC),
    surfaceVariant = Color(0xFF47464A), onSurfaceVariant = Color(0xFFBDBAC0), surfaceTint = Color(0xFFF6AD53),
    inverseSurface = Color(0xFFE5E1E6), inverseOnSurface = Color(0xFF313034), outline = Color(0xFF929094), outlineVariant = Color(0xFF47464A),
    surfaceBright = Color(0xFF39393C), surfaceDim = Color(0xFF131316), surfaceContainerLowest = Color(0xFF0E0E11), surfaceContainerLow = Color(0xFF1C1B1F),
    surfaceContainer = Color(0xFF201F23), surfaceContainerHigh = Color(0xFF2A292D), surfaceContainerHighest = Color(0xFF353438),
)

@Immutable
class Paint(
    val dark: Boolean,
    val card: Color,
    val field: Color,
    val accentText: Color,
)

val LocalPaint = staticCompositionLocalOf<Paint> { error("No theme") }

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int, width: Float = 100f, round: Float = 0f, named: Int = weight) = Font(
    R.font.google_sans_flex, FontWeight(named),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width), FontVariation.Setting("ROND", round)),
)

private val Sans = FontFamily(sans(400), sans(500), sans(620, named = 600), sans(710, named = 700))
val TitleFont = FontFamily(sans(750, 110f, 100f, named = 700))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val Letters = Typography(fontFamily = Sans).run {
    fun TextStyle.tight(weight: FontWeight? = null) = copy(letterSpacing = 0.sp, fontWeight = weight ?: fontWeight)
    fun title(size: Int, line: Int) = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.02).em)
    copy(
        displaySmall = title(38, 44),
        headlineMedium = title(29, 33),
        headlineSmall = title(22, 28),
        titleLarge = titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.tight(FontWeight.SemiBold).copy(fontSize = 16.5.sp, lineHeight = 21.5.sp),
        titleSmall = titleSmall.tight(FontWeight.Bold),
        bodyLarge = bodyLarge.tight().copy(fontSize = 15.5.sp, lineHeight = 23.5.sp),
        bodyMedium = bodyMedium.tight(),
        bodySmall = bodySmall.tight().copy(fontSize = 13.5.sp, lineHeight = 18.sp),
        labelLarge = labelLarge.tight(FontWeight.SemiBold).copy(fontSize = 15.sp),
        labelMedium = labelMedium.tight(FontWeight.Bold),
    )
}

@Composable
fun isDark(store: Store): Boolean = when (store.theme) {
    Theme.SYSTEM -> isSystemInDarkTheme()
    Theme.LIGHT -> false
    Theme.DARK -> true
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderTheme(store: Store, content: @Composable () -> Unit) {
    val dark = isDark(store)
    val base = if (dark) OrangeDark else OrangeLight
    val page = if (dark) base.surface else base.surfaceContainer
    val paint = Paint(
        dark,
        card = if (dark) base.surfaceContainer else base.surfaceContainerLowest,
        field = base.surfaceContainerHighest,
        accentText = if (dark) Color(0xFFF6AD53) else Color(0xFF875300),
    )
    CompositionLocalProvider(LocalPaint provides paint) {
        MaterialExpressiveTheme(
            colorScheme = base.copy(background = page, surface = page),
            motionScheme = MotionScheme.expressive(), typography = Letters, content = content,
        )
    }
}
