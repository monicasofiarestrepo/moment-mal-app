package app.momentmal.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.momentmal.R
import app.momentmal.srs.Mastery

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Accent colour families; [dark]/[light] are tuned for the respective background. */
enum class Accent(val dark: Color, val light: Color) {
    SALBEI(Color(0xFF8FB3A3), Color(0xFF4E7D6A)),
    OZEAN(Color(0xFF8BB0D6), Color(0xFF3F6E9E)),
    LAVENDEL(Color(0xFFB4A4D8), Color(0xFF6B5A9E)),
    KORALLE(Color(0xFFE09A88), Color(0xFFB05A45)),
    SAND(Color(0xFFD4B87E), Color(0xFF8C6D2C)),
}

data class Palette(
    val isDark: Boolean,
    val bg: Color, val surface: Color, val surfaceHigh: Color, val border: Color,
    val text: Color, val muted: Color, val accent: Color,
    val red: Color, val yellow: Color, val green: Color, val blue: Color,
) {
    companion object {
        fun of(accent: Accent, dark: Boolean) = if (dark) Palette(
            isDark = true,
            bg = Color(0xFF111418), surface = Color(0xFF1A1F25), surfaceHigh = Color(0xFF20262D), border = Color(0xFF262C33),
            text = Color(0xFFE7E3DA), muted = Color(0xFF8C939C), accent = accent.dark,
            red = Color(0xFFC88080), yellow = Color(0xFFD4B26E), green = Color(0xFF8DB895), blue = Color(0xFF8BA6C6),
        ) else Palette(
            isDark = false,
            bg = Color(0xFFF6F4EF), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFF0EDE6), border = Color(0xFFE2DDD3),
            text = Color(0xFF1F2328), muted = Color(0xFF6B7178), accent = accent.light,
            red = Color(0xFFB85C5C), yellow = Color(0xFF9C7A28), green = Color(0xFF4F8A5B), blue = Color(0xFF4F72A0),
        )
    }
}

/**
 * Look settings, read synchronously at start (SharedPreferences) so there is no flash.
 * Backed by snapshot state: changing them recomposes every screen.
 */
object UiSettings {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var accent by mutableStateOf(Accent.LAVENDEL)
        private set
    /** Updated by each activity (they are recreated when the system switches dark/light). */
    var systemDark by mutableStateOf(true)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = prefs(ctx)
        mode = runCatching { ThemeMode.valueOf(p.getString("mode", null)!!) }.getOrDefault(ThemeMode.SYSTEM)
        accent = runCatching { Accent.valueOf(p.getString("accent", null)!!) }.getOrDefault(Accent.LAVENDEL)
        systemDark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        // keep the launcher icon in the chosen colour (e.g. after an update, or a colour chosen before icons followed it)
        AppIcon.apply(ctx, accent)
    }

    fun setMode(ctx: Context, m: ThemeMode) { mode = m; prefs(ctx).edit().putString("mode", m.name).apply() }
    fun setAccent(ctx: Context, a: Accent) { accent = a; prefs(ctx).edit().putString("accent", a.name).apply(); AppIcon.apply(ctx, a) }

    val isDark get() = when (mode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> systemDark }
}

/** Colours of the current theme. `Sage` is the accent (the original sage green by default). */
object MM {
    private val cache = HashMap<Pair<Accent, Boolean>, Palette>()
    val p: Palette get() = (UiSettings.accent to UiSettings.isDark).let { k -> cache.getOrPut(k) { Palette.of(k.first, k.second) } }

    val Bg get() = p.bg
    val Surface get() = p.surface
    val SurfaceHigh get() = p.surfaceHigh
    val Border get() = p.border
    val Text get() = p.text
    val Muted get() = p.muted
    val Sage get() = p.accent

    val Red get() = p.red
    val Yellow get() = p.yellow
    val Green get() = p.green
    val Blue get() = p.blue

    fun artikel(a: String?) = when (a) {
        "der" -> Blue
        "die" -> Red
        "das" -> Green
        else -> Text
    }

    /**
     * Mastery levels: distinct hues (amber → green → blue → pink) so neighbouring levels are
     * easy to tell apart, chosen per theme and checked for colour-blind separation.
     * NEU stays the neutral track colour.
     */
    fun mastery(m: Mastery) = if (p.isDark) when (m) {
        Mastery.NEU -> Border
        Mastery.LERNEN -> Color(0xFFC98530)
        Mastery.JUNG -> Color(0xFF4DB088)
        Mastery.GEFESTIGT -> Color(0xFF4E8FD6)
        Mastery.GEMEISTERT -> Color(0xFFD0619E)
    } else when (m) {
        Mastery.NEU -> Border
        Mastery.LERNEN -> Color(0xFFD9891A)
        Mastery.JUNG -> Color(0xFF3E9A72)
        Mastery.GEFESTIGT -> Color(0xFF3A72B5)
        Mastery.GEMEISTERT -> Color(0xFFB0407E)
    }
}

val Atkinson = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

@OptIn(ExperimentalTextApi::class)
private fun literata(weight: Int, style: FontStyle = FontStyle.Normal) = Font(
    R.font.literata, FontWeight(weight), style,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Reading font for card content. */
val Literata = FontFamily(literata(400), literata(500), literata(600))

private val typography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        bodyLarge = bodyLarge.copy(fontFamily = Atkinson),
        bodyMedium = bodyMedium.copy(fontFamily = Atkinson),
        bodySmall = bodySmall.copy(fontFamily = Atkinson),
        labelLarge = labelLarge.copy(fontFamily = Atkinson, fontWeight = FontWeight.Bold),
        labelMedium = labelMedium.copy(fontFamily = Atkinson),
        labelSmall = labelSmall.copy(fontFamily = Atkinson, letterSpacing = 1.2.sp),
    )
}

object CardText {
    val big get() = TextStyle(fontFamily = Literata, fontWeight = FontWeight(500), fontSize = 25.sp, lineHeight = 34.sp, color = MM.Text)
    val body get() = TextStyle(fontFamily = Literata, fontSize = 18.sp, lineHeight = 28.sp, color = MM.Text)
    val exampleDe get() = TextStyle(fontFamily = Literata, fontStyle = FontStyle.Italic, fontSize = 17.sp, lineHeight = 26.sp, color = MM.Text)
    val muted get() = TextStyle(fontFamily = Atkinson, fontSize = 15.sp, lineHeight = 22.sp, color = MM.Muted)
    val label get() = TextStyle(fontFamily = Atkinson, fontSize = 12.sp, letterSpacing = 1.2.sp, color = MM.Muted)
    val hint get() = TextStyle(fontFamily = Atkinson, fontSize = 14.sp, lineHeight = 21.sp, color = MM.Sage)
}

@Composable
fun MomentMalTheme(content: @Composable () -> Unit) {
    val scheme = if (MM.p.isDark) darkColorScheme(
        primary = MM.Sage, onPrimary = MM.Bg,
        background = MM.Bg, onBackground = MM.Text,
        surface = MM.Surface, onSurface = MM.Text,
        surfaceVariant = MM.SurfaceHigh, onSurfaceVariant = MM.Muted,
        outline = MM.Border, error = MM.Red,
    ) else lightColorScheme(
        primary = MM.Sage, onPrimary = MM.Surface,
        background = MM.Bg, onBackground = MM.Text,
        surface = MM.Surface, onSurface = MM.Text,
        surfaceVariant = MM.SurfaceHigh, onSurfaceVariant = MM.Muted,
        outline = MM.Border, error = MM.Red,
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = typography,
        content = content,
    )
}

/** Theme + transparent system bars with icons that match light/dark; follows theme changes. */
fun ComponentActivity.setThemedContent(content: @Composable () -> Unit) {
    UiSettings.load(this)
    setContent {
        val dark = MM.p.isDark
        val bg = MM.Bg
        LaunchedEffect(dark, bg) {
            val t = android.graphics.Color.TRANSPARENT
            enableEdgeToEdge(
                statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
            )
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg.toArgb()))
        }
        MomentMalTheme(content)
    }
}
