package app.momentmal.blocker

/**
 * Websites of well-known distracting apps, so blocking an app can block its website too.
 * Pure; unit-tested in AppDomainsTest. Domains are in [WebRules.normalizeDomain] form
 * (no scheme, no "www."); subdomains such as m.youtube.com are matched by [WebRules.match].
 */
object AppDomains {
    val BY_PACKAGE: Map<String, List<String>> = mapOf(
        "com.instagram.android" to listOf("instagram.com"),
        "com.instagram.barcelona" to listOf("threads.net", "threads.com"), // Threads
        "com.facebook.katana" to listOf("facebook.com"),
        "com.facebook.lite" to listOf("facebook.com"),
        "com.facebook.orca" to listOf("messenger.com"),
        "com.zhiliaoapp.musically" to listOf("tiktok.com"), // TikTok
        "com.ss.android.ugc.trill" to listOf("tiktok.com"), // TikTok (other regions)
        "com.zhiliaoapp.musically.go" to listOf("tiktok.com"), // TikTok Lite
        "com.google.android.youtube" to listOf("youtube.com"),
        "com.twitter.android" to listOf("x.com", "twitter.com"), // X
        "com.reddit.frontpage" to listOf("reddit.com"),
        "com.snapchat.android" to listOf("snapchat.com"),
        "com.pinterest" to listOf("pinterest.com"),
        "com.netflix.mediaclient" to listOf("netflix.com"),
        "tv.twitch.android.app" to listOf("twitch.tv"),
        "com.linkedin.android" to listOf("linkedin.com"),
        "com.tumblr" to listOf("tumblr.com"),
        "com.ninegag.android.app" to listOf("9gag.com"),
        "com.discord" to listOf("discord.com"),
        "xyz.blueskyweb.app" to listOf("bsky.app"), // Bluesky
        "com.quora.android" to listOf("quora.com"),
        "com.amazon.avod.thirdpartyclient" to listOf("primevideo.com"), // Prime Video
        "com.disney.disneyplus" to listOf("disneyplus.com"),
        "com.vimeo.android.videoapp" to listOf("vimeo.com"),
        "com.tinder" to listOf("tinder.com"),
    )

    /** Websites of one app (empty if unknown). */
    fun of(pkg: String): List<String> = BY_PACKAGE[pkg].orEmpty()

    /** Websites of all [pkgs]. */
    fun forApps(pkgs: Collection<String>): Set<String> = pkgs.flatMap(::of).toSet()

    data class Change(val add: Set<String> = emptySet(), val remove: Set<String> = emptySet())

    /**
     * Websites to add/remove when [pkg] gets (un)blocked; [blockedAfter] = blocked apps after the change.
     * A site another still-blocked app maps to stays (TikTok has several packages).
     */
    fun forToggle(pkg: String, blocked: Boolean, blockedAfter: Set<String>): Change =
        if (blocked) Change(add = of(pkg).toSet())
        else Change(remove = of(pkg).toSet() - forApps(blockedAfter - pkg))

    /** Websites to add/remove when "also block their websites" is switched for the [blocked] apps. */
    fun forSwitch(on: Boolean, blocked: Set<String>): Change =
        if (on) Change(add = forApps(blocked)) else Change(remove = forApps(blocked))

    /** The switch shows "on" when every known website of the [blocked] apps is already blocked. */
    fun allBlocked(blocked: Set<String>, domains: Set<String>): Boolean = forApps(blocked).all { it in domains }
}
