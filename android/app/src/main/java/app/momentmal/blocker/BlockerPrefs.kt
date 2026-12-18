package app.momentmal.blocker

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

private val Context.blockerStore by preferencesDataStore("blocker")

/** Fast, immutable view of the blocker settings for the accessibility service. */
data class BlockerSnapshot(
    val blocked: Set<String> = BlockerPrefs.DEFAULT_BLOCKED,
    val domains: Set<String> = BlockerPrefs.DEFAULT_DOMAINS,
    /** Grace per key: package name, or "web:<domain>". */
    val graceUntil: Map<String, Long> = emptyMap(),
    /** Skips used today, and how many a day are allowed (a time setting, 3 by default). */
    val skipsUsed: Int = 0,
    val skipsPerDay: Int = BlockerPrefs.SKIPS_PER_DAY,
    /** The one vacation (ISO dates, both included): no sessions on those days. */
    val vacationStart: String? = null,
    val vacationEnd: String? = null,
    val appLimitMin: Int = BlockerPrefs.DEFAULT_APP_LIMIT,
    val totalLimitMin: Int = BlockerPrefs.DEFAULT_TOTAL_LIMIT,
    /** ISO date of the current pause, if any. Compared to the clock on every read, so it ends at midnight. */
    val pauseDay: String? = null,
    val pausesLeft: Int = BlockerPrefs.PAUSES_PER_MONTH,
    /** ISO date on which the user switched Moment mal off "just for today" (instead of uninstalling). */
    val offDay: String? = null,
    /** ISO dates of all pause days (they don't break the streak). */
    val pauseDays: Set<String> = emptySet(),
    /** Strict mode (effective value: a pending switch-off only counts from its day on). */
    val strict: Boolean = true,
    /** Relaxing changes confirmed with 30 questions, waiting for [pendingDay]. */
    val pending: PendingChanges = PendingChanges(),
    /** Days on which the watchdog found the accessibility service switched off. */
    val protectionOffDays: Set<String> = emptySet(),
    /** Free minutes after a completed challenge, per key (package or "web:<domain>"); missing = default. */
    val freeMinutes: Map<String, Int> = emptyMap(),
    /** Questions per challenge within the limits (over the limit it scales from this). */
    val baseQuestions: Int = LimitRules.BASE,
    /** Questions once over a limit; null = 2 × [baseQuestions]. */
    val overQuestionsSet: Int? = null,
    /** Extra questions for every further 2 h over; null = [baseQuestions]. */
    val extraQuestionsSet: Int? = null,
    /** "Minuten pro Frage": free time = answered questions × [minutesPerQuestion]. */
    val perQuestion: Boolean = false,
    val minutesPerQuestion: Int = TimeSettings.DEFAULT_MIN_PER_QUESTION,
    /** A finished challenge unlocks every blocked app/site, not only the one that was opened. */
    val unlockAll: Boolean = false,
    /** Time settings (pref names, e.g. "app_limit_min", "freemin_<key>") changed only for today. */
    val todayOnly: Set<String> = emptySet(),
) {
    fun freeMinutesFor(key: String) = freeMinutes[key] ?: FreeTime.default(key)
    /** Grace for [key] itself, or — for distractions — the "all apps" grace. */
    fun inGrace(key: String, now: Long) =
        (graceUntil[key] ?: 0) > now || (!StrictRules.isProtectKey(key) && (graceUntil[BlockerPrefs.GRACE_ALL] ?: 0) > now)
    val overQuestions: Int get() = overQuestionsSet ?: (2 * baseQuestions)
    val extraQuestions: Int get() = extraQuestionsSet ?: baseQuestions
    fun demand(appUsedMs: Long, totalUsedMs: Long) =
        LimitRules.demand(appUsedMs, totalUsedMs, appLimitMs, totalLimitMs, baseQuestions, overQuestions, extraQuestions)
    val skipsLeft: Int get() = (skipsPerDay - skipsUsed).coerceAtLeast(0)
    /** Today falls inside the vacation. */
    val onVacation: Boolean get() = VacationRules.covers(vacationStart, vacationEnd, LocalDate.now())
    /** A vacation that is running or still to come; while there is one, no other can be planned. */
    val vacationPlanned: Boolean get() = VacationRules.planned(vacationEnd, LocalDate.now())
    val pausedToday: Boolean get() = LocalDate.now().toString().let { pauseDay == it || offDay == it }
    val appLimitMs get() = appLimitMin * 60_000L
    val totalLimitMs get() = totalLimitMin * 60_000L
}

class BlockerPrefs(private val context: Context) {
    private val store get() = context.blockerStore

    /**
     * Re-emitted when the stored settings change *and* when the date changes, so day-bound
     * values (pause, skips, "nur heute" overrides, due relaxations) roll over at midnight
     * without the app having to be opened.
     */
    val snapshot: Flow<BlockerSnapshot> = combine(store.data, dayChanges()) { p, _ -> p.toSnapshot() }

    private fun dayChanges(): Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(60_000)
        }
    }.distinctUntilChanged()

    private fun Preferences.toSnapshot(): BlockerSnapshot {
        val grace = asMap().entries
            .filter { it.key.name.startsWith(GRACE_PREFIX) }
            .associate { it.key.name.removePrefix(GRACE_PREFIX) to (it.value as Long) }
        val today = LocalDate.now().toString()
        val month = YearMonth.now().toString()
        val skipsUsed = if (this[SKIP_DAY] == today) this[SKIP_USED] ?: 0 else 0
        val pausesUsed = if (this[PAUSE_MONTH] == month) this[PAUSE_USED] ?: 0 else 0
        val base = BlockerSnapshot(
            blocked = this[BLOCKED] ?: DEFAULT_BLOCKED,
            domains = this[DOMAINS] ?: DEFAULT_DOMAINS,
            graceUntil = grace,
            skipsUsed = skipsUsed,
            skipsPerDay = this[intPreferencesKey(TimeSettings.SKIPS)] ?: SKIPS_PER_DAY,
            vacationStart = this[VACATION_START],
            vacationEnd = this[VACATION_END],
            appLimitMin = this[APP_LIMIT] ?: DEFAULT_APP_LIMIT,
            totalLimitMin = this[TOTAL_LIMIT] ?: DEFAULT_TOTAL_LIMIT,
            pauseDay = this[PAUSE_DAY],
            offDay = this[OFF_DAY],
            pausesLeft = (PAUSES_PER_MONTH - pausesUsed).coerceAtLeast(0),
            pauseDays = this[PAUSE_DAYS] ?: emptySet(),
            strict = this[STRICT] ?: true,
            pending = pendingOf(this),
            protectionOffDays = this[PROTECTION_OFF_DAYS] ?: emptySet(),
            freeMinutes = asMap().entries
                .filter { it.key.name.startsWith(FREE_PREFIX) }
                .associate { it.key.name.removePrefix(FREE_PREFIX) to (it.value as Int) },
            baseQuestions = this[intPreferencesKey(TimeSettings.BASE_QUESTIONS)] ?: LimitRules.BASE,
            overQuestionsSet = this[intPreferencesKey(TimeSettings.OVER_QUESTIONS)],
            extraQuestionsSet = this[intPreferencesKey(TimeSettings.EXTRA_QUESTIONS)],
            perQuestion = this[PER_QUESTION] ?: false,
            minutesPerQuestion = this[intPreferencesKey(TimeSettings.MIN_PER_QUESTION)] ?: TimeSettings.DEFAULT_MIN_PER_QUESTION,
            unlockAll = this[UNLOCK_ALL] ?: false,
        )
        val effective = StrictRules.effective(base, LocalDate.now())
        // "Nur heute" overrides win over everything for the rest of the day.
        if (this[TODAY_DAY] != today) return effective
        val todayValues = asMap().entries
            .filter { it.key.name.startsWith(TODAY_PREFIX) && it.value is Int }
            .associate { it.key.name.removePrefix(TODAY_PREFIX) to (it.value as Int) }
        return effective.copy(
            appLimitMin = todayValues[TimeSettings.APP_LIMIT] ?: effective.appLimitMin,
            totalLimitMin = todayValues[TimeSettings.TOTAL_LIMIT] ?: effective.totalLimitMin,
            baseQuestions = todayValues[TimeSettings.BASE_QUESTIONS] ?: effective.baseQuestions,
            overQuestionsSet = todayValues[TimeSettings.OVER_QUESTIONS] ?: effective.overQuestionsSet,
            extraQuestionsSet = todayValues[TimeSettings.EXTRA_QUESTIONS] ?: effective.extraQuestionsSet,
            minutesPerQuestion = todayValues[TimeSettings.MIN_PER_QUESTION] ?: effective.minutesPerQuestion,
            skipsPerDay = todayValues[TimeSettings.SKIPS] ?: effective.skipsPerDay,
            freeMinutes = effective.freeMinutes + todayValues
                .filterKeys { it.startsWith(FREE_PREFIX) }
                .mapKeys { it.key.removePrefix(FREE_PREFIX) },
            todayOnly = todayValues.keys,
        )
    }

    private fun pendingOf(p: Preferences) = PendingChanges(
        unblock = p[P_UNBLOCK] ?: emptySet(),
        undomain = p[P_UNDOMAIN] ?: emptySet(),
        appLimitMin = p[P_APP_LIMIT],
        totalLimitMin = p[P_TOTAL_LIMIT],
        strictOff = p[P_STRICT_OFF] ?: false,
        day = p[P_DAY],
    )

    // ---------------------------------------------------------------- strict mode

    /** Tightening is immediate and cancels a conflicting pending relaxation. */
    suspend fun setStrict(on: Boolean) = store.edit {
        if (on) { it[STRICT] = true; it.remove(P_STRICT_OFF) } else it[STRICT] = false
    }

    /** Remembers a relaxing change; it becomes pending only after the 30-question challenge. */
    suspend fun stage(change: StagedChange) = store.edit { it[STAGED] = change.encode() }

    // ---------------------------------------------------------------- time settings

    /**
     * Changes a time setting (limits, questions, minutes per question, free time) without any
     * challenge — the UI asks "nur heute" or "dauerhaft" first. [name] is a [TimeSettings] name.
     * Permanent: replaces the base value (and any today-only value or pending raise).
     * Today only: overrides the base value until midnight.
     */
    suspend fun setTimeSetting(name: String, value: Int, todayOnly: Boolean) = store.edit {
        val v = TimeSettings.clamp(name, value)
        val today = LocalDate.now().toString()
        if (it[TODAY_DAY] != today) {
            // yesterday's overrides are over
            it.asMap().keys.filter { k -> k.name.startsWith(TODAY_PREFIX) }.forEach { k -> it.remove(k) }
            it.remove(TODAY_DAY)
        }
        if (todayOnly) {
            it[TODAY_DAY] = today
            it[intPreferencesKey(TODAY_PREFIX + name)] = v
        } else {
            it[intPreferencesKey(name)] = v
            it.remove(intPreferencesKey(TODAY_PREFIX + name))
            when (name) {
                TimeSettings.APP_LIMIT -> it.remove(P_APP_LIMIT)
                TimeSettings.TOTAL_LIMIT -> it.remove(P_TOTAL_LIMIT)
            }
        }
    }

    suspend fun setFreeMinutes(key: String, minutes: Int, todayOnly: Boolean = false) =
        setTimeSetting(TimeSettings.freeTime(key), minutes, todayOnly)

    suspend fun setPerQuestion(on: Boolean) = store.edit { it[PER_QUESTION] = on }

    suspend fun setUnlockAll(on: Boolean) = store.edit { it[UNLOCK_ALL] = on }

    /**
     * Called when the confirmation challenge is completed. More free time applies right away;
     * every other relaxation becomes pending (from tomorrow).
     */
    suspend fun confirmStaged() = store.edit {
        val c = it[STAGED]?.let(StagedChange::decode) ?: return@edit
        it.remove(STAGED)
        if (c is StagedChange.FreeTimeUp) {
            it[intPreferencesKey(FREE_PREFIX + c.key)] = c.minutes.coerceIn(FreeTime.MIN, FreeTime.MAX)
            return@edit
        }
        when (c) {
            is StagedChange.FreeTimeUp -> {}
            is StagedChange.Unblock -> it[P_UNBLOCK] = (it[P_UNBLOCK] ?: emptySet()) + c.pkg
            is StagedChange.Undomain -> it[P_UNDOMAIN] = (it[P_UNDOMAIN] ?: emptySet()) + c.domain
            is StagedChange.Limits -> { it[P_APP_LIMIT] = c.appMin; it[P_TOTAL_LIMIT] = c.totalMin }
            StagedChange.StrictOff -> it[P_STRICT_OFF] = true
        }
        it[P_DAY] = LocalDate.now().plusDays(1).toString()
    }

    /** Writes due pending changes into the base settings. Returns true if strict mode was just switched off. */
    suspend fun commitPending(): Boolean {
        var strictTurnedOff = false
        store.edit {
            val p = pendingOf(it)
            if (!p.isDue(LocalDate.now())) return@edit
            it[BLOCKED] = (it[BLOCKED] ?: DEFAULT_BLOCKED) - p.unblock
            it[DOMAINS] = (it[DOMAINS] ?: DEFAULT_DOMAINS) - p.undomain
            p.appLimitMin?.let { v -> it[APP_LIMIT] = v }
            p.totalLimitMin?.let { v -> it[TOTAL_LIMIT] = v }
            if (p.strictOff) { it[STRICT] = false; strictTurnedOff = true }
            clearPending(it)
        }
        return strictTurnedOff
    }

    private fun clearPending(m: MutablePreferences) {
        listOf(P_UNBLOCK, P_UNDOMAIN, P_APP_LIMIT, P_TOTAL_LIMIT, P_STRICT_OFF, P_DAY).forEach { k -> m.remove(k) }
    }

    suspend fun recordProtectionOff() = store.edit {
        it[PROTECTION_OFF_DAYS] = (it[PROTECTION_OFF_DAYS] ?: emptySet()) + LocalDate.now().toString()
    }

    /** Immediate change. In strict mode the UI only uses this for tightening (blocking). */
    suspend fun setBlocked(pkg: String, blocked: Boolean) = store.edit {
        val cur = it[BLOCKED] ?: DEFAULT_BLOCKED
        it[BLOCKED] = if (blocked) cur + pkg else cur - pkg
        if (blocked) it[P_UNBLOCK]?.let { p -> it[P_UNBLOCK] = p - pkg }
    }

    suspend fun setDomain(domain: String, blocked: Boolean) = store.edit {
        val cur = it[DOMAINS] ?: DEFAULT_DOMAINS
        it[DOMAINS] = if (blocked) cur + domain else cur - domain
        if (blocked) it[P_UNDOMAIN]?.let { p -> it[P_UNDOMAIN] = p - domain }
    }

    /** Immediate change (lowering in strict mode); cancels a pending raise. */
    suspend fun setLimits(appMin: Int, totalMin: Int) = store.edit {
        it[APP_LIMIT] = appMin
        it[TOTAL_LIMIT] = totalMin
        it.remove(P_APP_LIMIT)
        it.remove(P_TOTAL_LIMIT)
    }

    suspend fun grantGrace(key: String, minutes: Int = GRACE_MINUTES) {
        GraceMemory.grant(key, System.currentTimeMillis() + minutes * 60_000L)
        store.edit { it[longPreferencesKey(GRACE_PREFIX + key)] = System.currentTimeMillis() + minutes * 60_000L }
    }

    /** Consumes one of today's skips. Returns false when none are left. */
    suspend fun useSkip(): Boolean {
        var ok = false
        store.edit {
            val today = LocalDate.now().toString()
            val used = if (it[SKIP_DAY] == today) it[SKIP_USED] ?: 0 else 0
            val todayLimit = if (it[TODAY_DAY] == today) it[intPreferencesKey(TODAY_PREFIX + TimeSettings.SKIPS)] else null
            val limit = todayLimit ?: it[intPreferencesKey(TimeSettings.SKIPS)] ?: SKIPS_PER_DAY
            if (used < limit) {
                it[SKIP_DAY] = today
                it[SKIP_USED] = used + 1
                ok = true
            }
        }
        return ok
    }

    /**
     * Plans the vacation [start]..[end] (both included). Only one at a time: refused while another is
     * running or still to come. In strict mode it can start tomorrow at the earliest.
     */
    suspend fun setVacation(start: LocalDate, end: LocalDate): Boolean {
        var ok = false
        store.edit {
            val today = LocalDate.now()
            if (VacationRules.planned(it[VACATION_END], today)) return@edit
            if (!VacationRules.valid(start, end, today, strict = it[STRICT] ?: true)) return@edit
            it[VACATION_START] = start.toString()
            it[VACATION_END] = end.toString()
            ok = true
        }
        return ok
    }

    /** Ends (or calls off) the vacation right away. Always allowed: it only makes things stricter. */
    suspend fun endVacation() = store.edit {
        it.remove(VACATION_START)
        it.remove(VACATION_END)
    }

    /** "Desactivar por hoy": no quizzes until midnight; offered instead of uninstalling (no monthly limit). */
    suspend fun offToday() = store.edit { it[OFF_DAY] = LocalDate.now().toString() }

    /** Turns the blocker off until midnight. Max 3 per calendar month. */
    suspend fun usePauseDay(): Boolean {
        var ok = false
        store.edit {
            val today = LocalDate.now().toString()
            val month = YearMonth.now().toString()
            if (it[PAUSE_DAY] == today) { ok = true; return@edit }
            val used = if (it[PAUSE_MONTH] == month) it[PAUSE_USED] ?: 0 else 0
            if (used < PAUSES_PER_MONTH) {
                it[PAUSE_MONTH] = month
                it[PAUSE_USED] = used + 1
                it[PAUSE_DAY] = today
                it[PAUSE_DAYS] = (it[PAUSE_DAYS] ?: emptySet()) + today
                ok = true
            }
        }
        return ok
    }

    suspend fun current() = snapshot.first()

    /** Names of the settings actually stored (absent = default). Lets the onboarding recognise existing users. */
    suspend fun storedKeys(): Set<String> = store.data.first().asMap().keys.map { it.name }.toSet()

    /** Used by backup import. */
    suspend fun restore(blocked: Set<String>, domains: Set<String>, appMin: Int, totalMin: Int, pauseDays: Set<String>) = store.edit {
        it[BLOCKED] = blocked
        it[DOMAINS] = domains
        it[APP_LIMIT] = appMin
        it[TOTAL_LIMIT] = totalMin
        it[PAUSE_DAYS] = pauseDays
    }

    companion object {
        const val GRACE_MINUTES = 20
        const val SKIPS_PER_DAY = 3
        const val PAUSES_PER_MONTH = 3
        const val DEFAULT_APP_LIMIT = 30
        const val DEFAULT_TOTAL_LIMIT = 90
        private const val GRACE_PREFIX = "grace_"
        const val FREE_PREFIX = "freemin_"
        private const val TODAY_PREFIX = "today_"
        /** Grace key of "alle Apps frei". */
        const val GRACE_ALL = "all"
        private val TODAY_DAY = stringPreferencesKey("today_day")
        private val PER_QUESTION = booleanPreferencesKey("per_question")
        private val UNLOCK_ALL = booleanPreferencesKey("unlock_all")
        private val BLOCKED = stringSetPreferencesKey("blocked")
        private val DOMAINS = stringSetPreferencesKey("domains")
        private val SKIP_DAY = stringPreferencesKey("skip_day")
        private val SKIP_USED = intPreferencesKey("skip_used")
        private val APP_LIMIT = intPreferencesKey("app_limit_min")
        private val TOTAL_LIMIT = intPreferencesKey("total_limit_min")
        private val PAUSE_DAY = stringPreferencesKey("pause_day")
        private val PAUSE_MONTH = stringPreferencesKey("pause_month")
        private val PAUSE_USED = intPreferencesKey("pause_used")
        private val PAUSE_DAYS = stringSetPreferencesKey("pause_days")
        private val OFF_DAY = stringPreferencesKey("off_day")
        private val VACATION_START = stringPreferencesKey("vacation_start")
        private val VACATION_END = stringPreferencesKey("vacation_end")
        private val STRICT = booleanPreferencesKey("strict")
        private val STAGED = stringPreferencesKey("staged_change")
        private val P_UNBLOCK = stringSetPreferencesKey("pending_unblock")
        private val P_UNDOMAIN = stringSetPreferencesKey("pending_undomain")
        private val P_APP_LIMIT = intPreferencesKey("pending_app_limit")
        private val P_TOTAL_LIMIT = intPreferencesKey("pending_total_limit")
        private val P_STRICT_OFF = booleanPreferencesKey("pending_strict_off")
        private val P_DAY = stringPreferencesKey("pending_day")
        private val PROTECTION_OFF_DAYS = stringSetPreferencesKey("protection_off_days")

        val DEFAULT_BLOCKED = setOf(
            "com.instagram.android",
            "com.zhiliaoapp.musically", // TikTok
            "com.ss.android.ugc.trill", // TikTok (other regions)
            "com.pinterest",
            "com.facebook.katana",
            "com.google.android.youtube",
            "com.twitter.android", // X
            "com.reddit.frontpage",
        )

        val DEFAULT_DOMAINS = setOf(
            "instagram.com", "tiktok.com", "pinterest.com", "facebook.com",
            "youtube.com", "x.com", "twitter.com", "reddit.com",
        )
    }
}

/**
 * Grace granted in this process, visible to the accessibility service immediately
 * (the DataStore snapshot reaches it a moment later — returning to the app must not race it).
 */
object GraceMemory {
    private val until = java.util.concurrent.ConcurrentHashMap<String, Long>()
    fun grant(key: String, untilMs: Long) { until[key] = untilMs }
    fun inGrace(key: String, now: Long) =
        (until[key] ?: 0) > now || (!StrictRules.isProtectKey(key) && (until[BlockerPrefs.GRACE_ALL] ?: 0) > now)
}

/** Names and ranges of the settings that change "nur heute" or "dauerhaft". */
object TimeSettings {
    const val APP_LIMIT = "app_limit_min"
    const val TOTAL_LIMIT = "total_limit_min"
    const val BASE_QUESTIONS = "base_questions"
    const val MIN_PER_QUESTION = "min_per_question"
    const val OVER_QUESTIONS = "over_questions"
    const val EXTRA_QUESTIONS = "extra_questions_per_block"
    const val SKIPS = "skips_per_day"
    const val MAX_SKIPS = 99
    const val DEFAULT_MIN_PER_QUESTION = 2
    const val MAX_MIN_PER_QUESTION = 15
    /** Cap of the free time earned in "Minuten pro Frage" mode. */
    const val MAX_EARNED_MIN = 180

    fun freeTime(key: String) = BlockerPrefs.FREE_PREFIX + key

    fun clamp(name: String, v: Int) = when {
        name == APP_LIMIT || name == TOTAL_LIMIT -> v.coerceIn(5, 600)
        name == BASE_QUESTIONS -> v.coerceIn(LimitRules.MIN_BASE, LimitRules.MAX_BASE)
        name == MIN_PER_QUESTION -> v.coerceIn(1, MAX_MIN_PER_QUESTION)
        name == OVER_QUESTIONS -> v.coerceIn(1, LimitRules.MAX_OVER)
        name == EXTRA_QUESTIONS -> v.coerceIn(0, LimitRules.MAX_EXTRA)
        name == SKIPS -> v.coerceIn(0, MAX_SKIPS)
        name.startsWith(BlockerPrefs.FREE_PREFIX) -> v.coerceIn(FreeTime.MIN, FreeTime.MAX)
        else -> v
    }
}

/** The vacation: one date range (both ends included) with no learning sessions. */
object VacationRules {
    fun covers(start: String?, end: String?, day: LocalDate): Boolean {
        if (start == null || end == null) return false
        return !day.isBefore(LocalDate.parse(start)) && !day.isAfter(LocalDate.parse(end))
    }

    /** Running or still to come. A past one doesn't count, so the next can be planned. */
    fun planned(end: String?, today: LocalDate): Boolean = end != null && !LocalDate.parse(end).isBefore(today)

    /** First day a new vacation may start: today, or tomorrow in strict mode. */
    fun earliestStart(today: LocalDate, strict: Boolean): LocalDate = if (strict) today.plusDays(1) else today

    fun valid(start: LocalDate, end: LocalDate, today: LocalDate, strict: Boolean): Boolean =
        !start.isBefore(earliestStart(today, strict)) && !end.isBefore(start)
}
