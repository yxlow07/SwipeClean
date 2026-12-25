package app.swipeclean.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.swipeclean.R
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import com.composeunstyled.ProvideContentColor
import com.composeunstyled.ProvideTextStyle

/** Every colour the interface uses. A new theme is one more instance of this. */
@Immutable
data class Tokens(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val bin: Color,
    val keep: Color,
) {
    /**
     * The fill of anything you can tap or type in. A tint of the text colour, so it stands out
     * from the page and from panels in every theme, where [surface] barely does in the dark.
     */
    val control: Color get() = text.copy(alpha = if (dark) 0.14f else 0.08f)
}

private val light = Tokens(
    dark = false,
    background = Color(0xFFF6F7F9),
    surface = Color(0xFFFFFFFF),
    text = Color(0xFF15171C),
    muted = Color(0xFF5F6571),
    accent = Color(0xFF2F4BD8),
    onAccent = Color.White,
    bin = Color(0xFFC92A3E),
    keep = Color(0xFF0C7A5B),
)

private val dark = Tokens(
    dark = true,
    background = Color(0xFF121316),
    surface = Color(0xFF1C1E23),
    text = Color(0xFFECEEF2),
    muted = Color(0xFF9BA1AD),
    accent = Color(0xFF8C9EFF),
    onAccent = Color(0xFF121316),
    bin = Color(0xFFFF7482),
    keep = Color(0xFF55D3AC),
)

private val black = dark.copy(background = Color.Black, surface = Color(0xFF121316), onAccent = Color.Black)

private fun Tokens.with(accent: Accent): Tokens = copy(
    accent = when (accent) {
        Accent.Cobalt -> if (dark) Color(0xFF8C9EFF) else Color(0xFF2F4BD8)
        Accent.Teal -> if (dark) Color(0xFF5CD0D6) else Color(0xFF00707A)
        Accent.Plum -> if (dark) Color(0xFFD59CF0) else Color(0xFF7B2E9E)
        Accent.Amber -> if (dark) Color(0xFFF2C25B) else Color(0xFF8A5A00)
    },
)

/** Colours taken from the user's wallpaper (Android 12 and newer). */
private fun wallpaper(context: Context, isDark: Boolean): Tokens {
    fun color(id: Int) = Color(context.getColor(id))
    return if (isDark) {
        dark.copy(
            background = color(android.R.color.system_neutral1_900),
            surface = color(android.R.color.system_neutral1_800),
            text = color(android.R.color.system_neutral1_50),
            muted = color(android.R.color.system_neutral2_300),
            accent = color(android.R.color.system_accent1_200),
            onAccent = color(android.R.color.system_accent1_800),
        )
    } else {
        light.copy(
            background = color(android.R.color.system_neutral1_50),
            surface = color(android.R.color.system_neutral1_10),
            text = color(android.R.color.system_neutral1_900),
            muted = color(android.R.color.system_neutral2_700),
            accent = color(android.R.color.system_accent1_600),
        )
    }
}

@OptIn(ExperimentalTextApi::class)
private val grotesk = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.schibsted_grotesk,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
        )
    },
)

/** The type scale. */
object Type {
    private val base = TextStyle(fontFamily = grotesk)
    val display = base.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val title = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    val body = base.copy(fontSize = 16.sp, lineHeight = 22.sp)
    val label = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)

    /** Equal-width digits stop a changing number from shifting what is around it. */
    val counter = label.copy(fontFeatureSettings = "tnum")
}

private val LocalTokens = staticCompositionLocalOf { light }

object Theme {
    val colors: Tokens
        @Composable get() = LocalTokens.current
}

@Composable
fun tokensFor(mode: ThemeMode, accent: Accent): Tokens {
    val systemDark = isSystemInDarkTheme()
    return when (mode) {
        ThemeMode.System -> (if (systemDark) dark else light).with(accent)
        ThemeMode.Light -> light.with(accent)
        ThemeMode.Dark -> dark.with(accent)
        ThemeMode.Black -> black.with(accent)
        ThemeMode.Wallpaper -> wallpaper(LocalContext.current, systemDark)
    }
}

@Composable
fun AppTheme(tokens: Tokens, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTokens provides tokens) {
        ProvideContentColor(tokens.text) {
            ProvideTextStyle(Type.body, content)
        }
    }
}
