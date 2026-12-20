package cz.akcomat.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cz.akcomat.R
import cz.akcomat.data.Verdict

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1E7A3C), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F0DA), onPrimaryContainer = Color(0xFF002110),
    secondary = Color(0xFFB87900), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEBC2), onSecondaryContainer = Color(0xFF2A1A00),
    tertiary = Color(0xFF2C5FA8), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE6FA), onTertiaryContainer = Color(0xFF0A1C3A),
    error = Color(0xFFC62828), errorContainer = Color(0xFFFDE3E1), onErrorContainer = Color(0xFF5C0A0A),
    background = Color(0xFFF5F7F4), onBackground = Color(0xFF151A16),
    surface = Color(0xFFF5F7F4), onSurface = Color(0xFF151A16),
    surfaceVariant = Color(0xFFE6EBE5), onSurfaceVariant = Color(0xFF59625B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFECF0EB), surfaceContainerHighest = Color(0xFFE3E8E2),
    outline = Color(0xFFC9D0C8), outlineVariant = Color(0xFFE1E6E0),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF6FD38E), onPrimary = Color(0xFF00391A),
    primaryContainer = Color(0xFF1C4D2C), onPrimaryContainer = Color(0xFFC6F2D2),
    secondary = Color(0xFFFFC95C), onSecondary = Color(0xFF412D00),
    secondaryContainer = Color(0xFF4A3600), onSecondaryContainer = Color(0xFFFFE6B0),
    tertiary = Color(0xFF9DBEF5), onTertiary = Color(0xFF0B2A57),
    tertiaryContainer = Color(0xFF1F3A66), onTertiaryContainer = Color(0xFFDCE6FA),
    error = Color(0xFFFF8A80), errorContainer = Color(0xFF5A1414), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1210), onBackground = Color(0xFFE4E9E4),
    surface = Color(0xFF0E1210), onSurface = Color(0xFFE4E9E4),
    surfaceVariant = Color(0xFF242B26), onSurfaceVariant = Color(0xFFA5AEA7),
    surfaceContainerLowest = Color(0xFF0A0D0B), surfaceContainerLow = Color(0xFF161B18),
    surfaceContainer = Color(0xFF1A201C), surfaceContainerHigh = Color(0xFF222924), surfaceContainerHighest = Color(0xFF2B332D),
    outline = Color(0xFF3A433C), outlineVariant = Color(0xFF2A312C),
)

private fun typography(): Typography {
    val t = Typography()
    fun TextStyle.b() = copy(fontFamily = Barlow)
    return Typography(
        displaySmall = t.displaySmall.b(),
        headlineLarge = t.headlineLarge.b().copy(fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.b().copy(fontWeight = FontWeight.Bold, fontSize = 28.sp),
        headlineSmall = t.headlineSmall.b().copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.b().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.b().copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        titleSmall = t.titleSmall.b().copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        bodyLarge = t.bodyLarge.b(),
        bodyMedium = t.bodyMedium.b().copy(fontSize = 15.sp),
        bodySmall = t.bodySmall.b().copy(fontSize = 13.sp),
        labelLarge = t.labelLarge.b().copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = t.labelMedium.b().copy(fontWeight = FontWeight.SemiBold),
        labelSmall = t.labelSmall.b().copy(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    )
}

/** Barvy navíc, které Material schéma nemá. */
@Immutable
data class ExtraColors(
    val discount: Color,
    val onDiscount: Color,
    val saving: Color,
    val star: Color,
    val warning: Color,
    val imageTile: Color,
)

val LocalExtra = staticCompositionLocalOf {
    ExtraColors(Color.Red, Color.White, Color.Green, Color.Yellow, Color(0xFFE65100), Color.White)
}

@Composable
fun AkcomatTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val extra = if (dark) ExtraColors(
        discount = Color(0xFFFF5A4E), onDiscount = Color.White, saving = Color(0xFF6FD38E),
        star = Color(0xFFFFC95C), warning = Color(0xFFFFB74D), imageTile = Color(0xFFF2F2F2),
    ) else ExtraColors(
        discount = Color(0xFFE0322B), onDiscount = Color.White, saving = Color(0xFF1E7A3C),
        star = Color(0xFFE5A100), warning = Color(0xFFD35400), imageTile = Color.White,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = typography(), content = content)
    }
}

fun shopColor(shop: String): Color = when {
    shop.startsWith("Lidl") -> Color(0xFF0B5CC2)
    shop.startsWith("Kaufland") -> Color(0xFFE10915)
    shop.startsWith("Penny") -> Color(0xFFC2185B)
    shop.startsWith("Rohlík") -> Color(0xFF5E8E00)
    shop.startsWith("Albert") -> Color(0xFF00843D)
    shop.startsWith("BILLA") -> Color(0xFFD7262F)
    shop.startsWith("Tesco") -> Color(0xFF00539F)
    shop.startsWith("Globus") -> Color(0xFF8D6E63)
    else -> Color(0xFF757575)
}

fun verdictColor(l: Verdict.Level): Color = when (l) {
    Verdict.Level.TOP -> Color(0xFF2E9E50)
    Verdict.Level.GOOD -> Color(0xFF5DBB63)
    Verdict.Level.OK -> Color(0xFFF2A900)
    Verdict.Level.BAD -> Color(0xFFE53935)
    Verdict.Level.UNKNOWN -> Color(0xFF8A938C)
}
