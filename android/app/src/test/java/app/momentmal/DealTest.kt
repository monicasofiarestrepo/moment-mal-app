package app.momentmal

import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.LimitRules
import app.momentmal.ui.mix.Deal
import app.momentmal.ui.mix.DealWords
import app.momentmal.ui.mix.dealText
import org.junit.Assert.assertEquals
import org.junit.Test

class DealTest {
    private val en = DealWords(
        questions = { n -> if (n == 1) "$n question" else "$n questions" },
        duration = { m -> LimitRules.formatDuration(m * 60_000L) },
        unlock = "%1\$s to unlock",
        earnPerQuestion = "each one earns %1\$s of use (up to %2\$s)",
        freeFixed = "then %1\$s free",
        freeRange = "then %1\$s–%2\$s free, depending on the app",
        over = "Over %1\$s in one app or %2\$s in total today: %3\$s",
        overStep = "+%1\$s for every further %2\$s in an app (or %3\$s in total)",
    )

    @Test fun dealFollowsLimitRules() {
        val d = Deal.of(BlockerSnapshot(baseQuestions = 3, appLimitMin = 30, totalLimitMin = 90))
        assertEquals(3, d.questions)
        assertEquals(6, d.overQuestions)
        assertEquals(3, d.stepQuestions)
    }

    @Test fun fixedFreeTimeSummary() {
        val s = BlockerSnapshot(blocked = setOf("com.instagram.android"), domains = emptySet(), baseQuestions = 3, appLimitMin = 30, totalLimitMin = 90)
        val t = dealText(Deal.of(s), en)
        assertEquals("3 questions to unlock · then 15 min free", t.headline)
        assertEquals("Over 30 min in one app or 1 h 30 min in total today: 6 questions · +3 questions for every further 30 min in an app (or 1 h 30 min in total)", t.overLimit)
    }

    @Test fun freeTimeRangeAcrossApps() {
        // YouTube gets 45 min by default, the rest 15
        val s = BlockerSnapshot(baseQuestions = 1)
        assertEquals("1 question to unlock · then 15 min–45 min free, depending on the app", dealText(Deal.of(s), en).headline)
    }

    @Test fun minutesPerQuestionSummary() {
        val s = BlockerSnapshot(baseQuestions = 10, perQuestion = true, minutesPerQuestion = 5)
        assertEquals("10 questions to unlock · each one earns 5 min of use (up to 3 h 0 min)", dealText(Deal.of(s), en).headline)
    }
}
