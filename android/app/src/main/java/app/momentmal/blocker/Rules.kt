package app.momentmal.blocker

/** Pure rules, unit-tested in RulesTest. */
object LimitRules {
    /** Default number of questions within the limits (changeable in the app). */
    const val BASE = 10
    const val MIN_BASE = 1
    const val MAX_BASE = 50

    data class Demand(val required: Int, val overMs: Long)

    const val MAX_OVER = 100
    const val MAX_EXTRA = 50

    /**
     * Within limits: [base] questions (default 10). Over the per-app or the total limit:
     * [overQuestions] (default 2 × base), plus [extraPerBlock] (default base) every time the
     * exceeded limit is used up once more — with a 30-min app limit at 60, 90, 120 min …;
     * for the total limit in steps of the total limit. Whichever limit costs more wins.
     */
    fun demand(
        appUsedMs: Long, totalUsedMs: Long, appLimitMs: Long, totalLimitMs: Long, base: Int = BASE,
        overQuestions: Int = 2 * base, extraPerBlock: Int = base,
    ): Demand {
        val overApp = appUsedMs - appLimitMs
        val overTotal = totalUsedMs - totalLimitMs
        val over = maxOf(overApp, overTotal)
        if (over <= 0) return Demand(base, 0)
        fun blocks(overMs: Long, limitMs: Long) = if (overMs > 0 && limitMs > 0) (overMs / limitMs).toInt() else 0
        val blocks = maxOf(blocks(overApp, appLimitMs), blocks(overTotal, totalLimitMs))
        return Demand(overQuestions + extraPerBlock * blocks, over)
    }

    fun formatDuration(ms: Long): String {
        val min = ms / 60_000
        val h = min / 60
        return if (h > 0 && min % 60 == 0L) "$h h" else if (h > 0) "$h h ${min % 60} min" else "$min min"
    }
}

/** Browser address bars and domain matching. */
object WebRules {
    /** Browser package → view id of its address bar. */
    val URL_BARS = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
    )

    const val WEB_PREFIX = "web:"

    /** "https://www.instagram.com/p/x?y" → "instagram.com". Null for search terms / garbage. */
    fun hostOf(text: String?): String? {
        var t = text?.trim()?.lowercase() ?: return null
        if (t.isEmpty() || ' ' in t) return null
        t = t.removePrefix("https://").removePrefix("http://")
        val host = t.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if ('.' !in host) return null
        return host.removePrefix("www.")
    }

    /** The blocked domain this host belongs to (subdomains included), or null. */
    fun match(host: String, domains: Set<String>): String? =
        domains.firstOrNull { host == it || host.endsWith(".$it") }

    fun normalizeDomain(input: String): String? = hostOf(input)
}
