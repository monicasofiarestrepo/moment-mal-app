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
import androidx.compose.ui.graphics.Brush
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

/**
 * Colour themes. Each one is a small family, not a single colour: a lead hue plus three companions
 * that go well with it (e.g. purple → pink, peach, teal), and backgrounds faintly tinted with the
 * lead hue. Generated in OKLCH at one lightness/chroma per mode (dark L 0.685 / C 0.125, light
 * L 0.55 / C 0.15) so they feel lively but never neon, and checked for contrast against the surfaces.
 * [dark]/[light] = the lead colour.
 */
enum class Accent(
    private val darkFamily: List<Long>, private val lightFamily: List<Long>,
    /** bg, surface, surfaceHigh, border */
    private val darkBase: List<Long>, private val lightBase: List<Long>,
) {
    SALBEI(
        listOf(0xFF50B077, 0xFFBD932D, 0xFFDC7A6B, 0xFF44A3DF), listOf(0xFF008A48, 0xFF996700, 0xFFB94739, 0xFF0079BF),
        listOf(0xFF09100B, 0xFF101B14, 0xFF16241B, 0xFF223227), listOf(0xFFF3F8F4, 0xFFFFFFFF, 0xFFE7F2EA, 0xFFD3E3D8),
    ),
    OZEAN(
        listOf(0xFF629CE6, 0xFF00B1B2, 0xFFDC7972, 0xFFB8962C), listOf(0xFF2971C6, 0xFF008A8D, 0xFFB94642, 0xFF936B00),
        listOf(0xFF0A0F15, 0xFF111922, 0xFF18212D, 0xFF242F3D), listOf(0xFFF3F7FC, 0xFFFFFFFF, 0xFFE7EFF9, 0xFFD5DFED),
    ),
    LAVENDEL(
        listOf(0xFFA089DF, 0xFFD378A5, 0xFFD7814E, 0xFF00B29D), listOf(0xFF795BBF, 0xFFAF467E, 0xFFB45000, 0xFF008C75),
        listOf(0xFF0F0D15, 0xFF191621, 0xFF211E2C, 0xFF2F2B3B), listOf(0xFFF7F6FC, 0xFFFFFFFF, 0xFFEFEDF8, 0xFFDFDBEC),
    ),
    KORALLE(
        listOf(0xFFDB7B63, 0xFFD378A5, 0xFFBD932D, 0xFF00B2A4), listOf(0xFFB8492E, 0xFFAF467E, 0xFF996700, 0xFF008C7D),
        listOf(0xFF150C0A, 0xFF211511, 0xFF2C1C18, 0xFF3B2824), listOf(0xFFFCF5F3, 0xFFFFFFFF, 0xFFF9EBE7, 0xFFECD9D4),
    ),
    SAND(
        listOf(0xFFC2902F, 0xFFD97F55, 0xFFD9778F, 0xFF5BAF70), listOf(0xFF9E6400, 0xFFB64E10, 0xFFB64466, 0xFF05893E),
        listOf(0xFF120E07, 0xFF1E170C, 0xFF271F12, 0xFF362C1C), listOf(0xFFFAF6F1, 0xFFFFFFFF, 0xFFF4EEE3, 0xFFE6DDCE),
    );

    fun family(dark: Boolean): List<Color> = (if (dark) darkFamily else lightFamily).map { Color(it) }
    fun base(dark: Boolean): List<Color> = (if (dark) darkBase else lightBase).map { Color(it) }
    val dark: Color get() = Color(darkFamily[0])
    val light: Color get() = Color(lightFamily[0])
}

data class Palette(
    val isDark: Boolean,
    val bg: Color, val surface: Color, val surfaceHigh: Color, val border: Color,
    val text: Color, val muted: Color,
    /** Lead colour of the theme, then its three companions. */
    val accent: Color, val accent2: Color, val accent3: Color, val accent4: Color,
    val red: Color, val yellow: Color, val green: Color, val blue: Color,
) {
    val family get() = listOf(accent, accent2, accent3, accent4)

    companion object {
        fun of(accent: Accent, dark: Boolean): Palette {
            val f = accent.family(dark)
            val b = accent.base(dark)
            return if (dark) Palette(
                isDark = true,
                bg = b[0], surface = b[1], surfaceHigh = b[2], border = b[3],
                text = Color(0xFFECE8F0), muted = Color(0xFF9A96A6),
                accent = f[0], accent2 = f[1], accent3 = f[2], accent4 = f[3],
                red = Color(0xFFC88080), yellow = Color(0xFFD4B26E), green = Color(0xFF8DB895), blue = Color(0xFF8BA6C6),
            ) else Palette(
                isDark = false,
                bg = b[0], surface = b[1], surfaceHigh = b[2], border = b[3],
                text = Color(0xFF1F1D26), muted = Color(0xFF6B6878),
                accent = f[0], accent2 = f[1], accent3 = f[2], accent4 = f[3],
                red = Color(0xFFB85C5C), yellow = Color(0xFF9C7A28), green = Color(0xFF4F8A5B), blue = Color(0xFF4F72A0),
            )
        }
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
        TopicColors.load(ctx)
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
    /** Companions of the theme colour (e.g. purple → pink, peach, teal). */
    val Accent2 get() = p.accent2
    val Accent3 get() = p.accent3
    val Accent4 get() = p.accent4

    /** The theme's signature gradient: lead colour → first companion. */
    val gradient: Brush get() = Brush.linearGradient(listOf(p.accent, p.accent2))
    fun gradient(alpha: Float): Brush = Brush.linearGradient(listOf(p.accent.copy(alpha = alpha), p.accent2.copy(alpha = alpha)))

    /**
     * For segment [i] of [n] in a row of total width [totalPx] with [gapPx] between segments:
     * its slice of one horizontal gradient over the whole row, so the segments read as a single bar.
     */
    fun spanGradient(i: Int, n: Int, totalPx: Float, gapPx: Float, colors: List<Color> = listOf(p.accent, p.accent2)): Brush {
        val segW = (totalPx - gapPx * (n - 1)) / n
        val start = -i * (segW + gapPx)
        return Brush.horizontalGradient(colors, startX = start, endX = start + totalPx)
    }

    /** A stable colour from the theme family for item [i] (topics, tiles…), so lists aren't all one colour. */
    fun family(i: Int): Color = p.family[((i % 4) + 4) % 4]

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
