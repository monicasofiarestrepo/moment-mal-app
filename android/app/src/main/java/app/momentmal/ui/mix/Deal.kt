package app.momentmal.ui.mix

import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.FreeTime
import app.momentmal.blocker.LimitRules
import app.momentmal.blocker.TimeSettings
import app.momentmal.blocker.WebRules

/**
 * "Your current deal": what a blocked app costs, derived from the blocker settings and
 * [LimitRules.demand] (so it can't drift from what the blocker really asks).
 */
data class Deal(
    /** Questions to unlock while within the limits. */
    val questions: Int,
    /** Questions once a limit is exceeded. */
    val overQuestions: Int,
    /** Extra questions for every [stepHours] further over the limit. */
    val stepQuestions: Int,
    val stepHours: Int,
    val appLimitMin: Int,
    val totalLimitMin: Int,
    /** "Minutes per question" mode: free time = answered × [minutesPerQuestion] (max [maxEarnedMin]). */
    val perQuestion: Boolean,
    val minutesPerQuestion: Int,
    val maxEarnedMin: Int,
    /** Otherwise: fixed free time per app/site after a challenge (range over the blocked ones). */
    val freeMinLow: Int,
    val freeMinHigh: Int,
) {
    companion object {
        fun of(s: BlockerSnapshot): Deal {
            val appMs = s.appLimitMs
            val totalMs = s.totalLimitMs
            val base = s.baseQuestions
            val justOver = LimitRules.demand(appMs + 1, 0, appMs, totalMs, base).required
            val oneStepMore = LimitRules.demand(appMs + LimitRules.EXTRA_BLOCK_MS + 1, 0, appMs, totalMs, base).required
            val keys = s.blocked + s.domains.map { WebRules.WEB_PREFIX + it }
            val free = keys.map { s.freeMinutesFor(it) }.ifEmpty { listOf(FreeTime.SHORT) }
            return Deal(
                questions = LimitRules.demand(0, 0, appMs, totalMs, base).required,
                overQuestions = justOver,
                stepQuestions = oneStepMore - justOver,
                stepHours = (LimitRules.EXTRA_BLOCK_MS / 3_600_000L).toInt(),
                appLimitMin = s.appLimitMin,
                totalLimitMin = s.totalLimitMin,
                perQuestion = s.perQuestion,
                minutesPerQuestion = s.minutesPerQuestion,
                maxEarnedMin = TimeSettings.MAX_EARNED_MIN,
                freeMinLow = free.min(),
                freeMinHigh = free.max(),
            )
        }
    }
}

/** Localised building blocks of the summary (from string resources in the app, literals in tests). */
class DealWords(
    /** "10 questions" (plural-aware). */
    val questions: (Int) -> String,
    /** Minutes → "1 h 30 min". */
    val duration: (Int) -> String,
    /** %1$s = questions → "10 questions to unlock". */
    val unlock: String,
    /** %1$s = minutes per question, %2$s = cap → "each one earns 2 min (up to 3 h)". */
    val earnPerQuestion: String,
    /** %1$s = duration → "then 15 min free". */
    val freeFixed: String,
    /** %1$s, %2$s = durations → "then 15–45 min free, depending on the app". */
    val freeRange: String,
    /** %1$s = app limit, %2$s = total limit, %3$s = questions → "Over 30 min in one app or 1 h 30 min in total today: 20 questions". */
    val over: String,
    /** %1$s = questions, %2$d = hours → "+10 questions for every 2 h more". */
    val overStep: String,
    val separator: String = " · ",
)

data class DealText(val headline: String, val overLimit: String)

/** Plain-language summary of the questions-per-minutes rule. Pure; unit-tested in DealTest. */
fun dealText(d: Deal, w: DealWords): DealText {
    val unlock = w.unlock.format(w.questions(d.questions))
    val reward = when {
        d.perQuestion -> w.earnPerQuestion.format(w.duration(d.minutesPerQuestion), w.duration(d.maxEarnedMin))
        d.freeMinLow == d.freeMinHigh -> w.freeFixed.format(w.duration(d.freeMinLow))
        else -> w.freeRange.format(w.duration(d.freeMinLow), w.duration(d.freeMinHigh))
    }
    val over = w.over.format(w.duration(d.appLimitMin), w.duration(d.totalLimitMin), w.questions(d.overQuestions))
    val step = if (d.stepQuestions > 0) w.separator + w.overStep.format(w.questions(d.stepQuestions), d.stepHours) else ""
    return DealText(headline = unlock + w.separator + reward, overLimit = over + step)
}
