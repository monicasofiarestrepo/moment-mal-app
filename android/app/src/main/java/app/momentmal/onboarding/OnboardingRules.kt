package app.momentmal.onboarding

import app.momentmal.blocker.BlockerPrefs
import app.momentmal.blocker.TimeSettings

/** What an install already has, read once when the onboarding flag is missing. Null = couldn't be read. */
data class ExistingData(
    /** Names of the stored blocker settings ([app.momentmal.blocker.BlockerPrefs.storedKeys]). */
    val blockerKeys: Set<String>,
    val reviewCount: Int?,
    val userCardCount: Int?,
)

enum class FirstRun {
    /** Show the onboarding (and remember that it started). */
    SHOW,
    /** An existing user updated the app: mark the onboarding done without showing it. */
    MARK_DONE,
    /** Already decided earlier: nothing to show. */
    DONE,
}

/** Pure first-run rules; unit-tested in OnboardingTest. */
object OnboardingRules {
    /**
     * Stored blocker settings that only exist after someone set the app up or used it
     * (bookkeeping such as "protection_off_days", written by the watchdog on a fresh install, doesn't count).
     */
    private val SETUP_KEYS = setOf(
        "blocked", "domains", "strict", "per_question", "unlock_all", "pause_days", "staged_change",
        TimeSettings.APP_LIMIT, TimeSettings.TOTAL_LIMIT, TimeSettings.BASE_QUESTIONS, TimeSettings.MIN_PER_QUESTION,
        TimeSettings.OVER_QUESTIONS, TimeSettings.EXTRA_QUESTIONS, "skip_used", "pause_used",
    )
    private val SETUP_PREFIXES = listOf(BlockerPrefs.FREE_PREFIX, "grace_", "pending_", "today_")

    fun hasSetup(blockerKeys: Set<String>): Boolean =
        blockerKeys.any { k -> k in SETUP_KEYS || SETUP_PREFIXES.any { k.startsWith(it) } }

    /**
     * [doneFlag]: the stored "onboarding_done" (true = finished, false = started but not finished, null = never decided).
     * A missing flag with any sign of earlier use — setup, answered questions, own cards, or data that
     * couldn't be read — means an existing user: never show it to them. [existing] is only needed when
     * the flag is missing.
     */
    fun decide(doneFlag: Boolean?, existing: ExistingData?): FirstRun = when (doneFlag) {
        true -> FirstRun.DONE
        false -> FirstRun.SHOW
        null -> if (existing == null || isExistingUser(existing)) FirstRun.MARK_DONE else FirstRun.SHOW
    }

    fun isExistingUser(e: ExistingData): Boolean =
        hasSetup(e.blockerKeys) || (e.reviewCount ?: 1) > 0 || (e.userCardCount ?: 1) > 0
}
