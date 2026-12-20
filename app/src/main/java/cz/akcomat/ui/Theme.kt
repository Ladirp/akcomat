package cz.akcomat.ui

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
import cz.akcomat.data.Verdict

private val Light = lightColorScheme(primary = Color(0xFF2E7D32), secondary = Color(0xFFF9A825), tertiary = Color(0xFF1565C0))
private val Dark = darkColorScheme(primary = Color(0xFF81C784), secondary = Color(0xFFFFD54F), tertiary = Color(0xFF90CAF9))

@Composable
fun AkcomatTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

fun shopColor(shop: String): Color = when {
    shop.startsWith("Lidl") -> Color(0xFF0050AA)
    shop.startsWith("Kaufland") -> Color(0xFFE10915)
    shop.startsWith("Penny") -> Color(0xFFB71C1C)
    shop.startsWith("Rohlík") -> Color(0xFF5E8E00)
    shop.startsWith("Albert") -> Color(0xFF00843D)
    shop.startsWith("BILLA") -> Color(0xFFC8102E)
    shop.startsWith("Tesco") -> Color(0xFF00539F)
    shop.startsWith("Globus") -> Color(0xFF6D4C41)
    else -> Color(0xFF616161)
}

fun verdictColor(l: Verdict.Level): Color = when (l) {
    Verdict.Level.TOP -> Color(0xFF1B5E20)
    Verdict.Level.GOOD -> Color(0xFF43A047)
    Verdict.Level.OK -> Color(0xFFF9A825)
    Verdict.Level.BAD -> Color(0xFFC62828)
    Verdict.Level.UNKNOWN -> Color(0xFF757575)
}
