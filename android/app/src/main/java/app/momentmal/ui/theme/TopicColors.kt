package app.momentmal.ui.theme

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color

/**
 * A colour per topic (deck). By default topic n gets colour n of the theme family, so the list is
 * colourful but stays in the theme's palette (and follows it when the theme changes). The user can
 * pick another one: a family colour ("f0".."f3", still follows the theme) or one of the extra hues
 * ("w0".."w9", made at the same lightness/chroma as the families so nothing looks neon).
 */
object TopicColors {
    private const val KEY = "topic_colors"

    /** Extra hues around the wheel (pink, coral, amber, olive, green, teal, sky, blue, violet, orchid). */
    private val wheelDark = listOf(0xFFD87797, 0xFFDB7B63, 0xFFC68D32, 0xFF9FA038, 0xFF65AE68, 0xFF0EB1A3, 0xFF2BA7D8, 0xFF7497E7, 0xFFA687DB, 0xFFC57CBE)
    private val wheelLight = listOf(0xFFB4446E, 0xFFB8492E, 0xFF986600, 0xFF767700, 0xFF278733, 0xFF058379, 0xFF077CA4, 0xFF466CC8, 0xFF8059BB, 0xFFA04C9A)

    private val chosen = mutableStateMapOf<String, String>()
    /** Deck ids in catalogue order: decides the default colours. */
    private val order = mutableStateListOf<String>()

    fun load(ctx: Context) {
        val raw = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getString(KEY, null) ?: return
        chosen.clear()
        raw.split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 } }.forEach { (k, v) -> chosen[k] = v }
    }

    /** Called whenever the catalogue loads, so defaults are stable and follow the topic order. */
    fun register(deckIds: List<String>) {
        if (deckIds != order.toList()) { order.clear(); order.addAll(deckIds) }
    }

    fun set(ctx: Context, deckId: String, swatch: String?) {
        if (swatch == null) chosen.remove(deckId) else chosen[deckId] = swatch
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit()
            .putString(KEY, chosen.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
    }

    fun choice(deckId: String): String? = chosen[deckId]

    /** The chosen colour, else the n-th swatch: the 4 theme colours first, then the extra hues, so topics rarely repeat. */
    fun color(deckId: String): Color = resolve(chosen[deckId]) ?: swatches().let { sw ->
        resolve(sw[order.indexOf(deckId).coerceAtLeast(0) % sw.size])!!
    }

    fun resolve(swatch: String?): Color? {
        val i = swatch?.drop(1)?.toIntOrNull() ?: return null
        return when (swatch[0]) {
            'f' -> MM.family(i)
            'w' -> (if (MM.p.isDark) wheelDark else wheelLight).getOrNull(i)?.let { Color(it) }
            else -> null
        }
    }

    /** Swatches for the picker: the theme family first, then the extra hues not too close to it. */
    fun swatches(): List<String> {
        val family = MM.p.family
        val wheel = (if (MM.p.isDark) wheelDark else wheelLight).map { Color(it) }
        fun dist(a: Color, b: Color) = (a.red - b.red) * (a.red - b.red) + (a.green - b.green) * (a.green - b.green) + (a.blue - b.blue) * (a.blue - b.blue)
        return (0..3).map { "f$it" } + wheel.indices.filter { i -> family.none { dist(it, wheel[i]) < 0.012f } }.map { "w$it" }
    }
}
