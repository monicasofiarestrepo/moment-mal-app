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
        unlock = "%1\$s to open an app",
        earnPerQuestion = "Each answer earns %1\$s of use (up to %2\$s).",
        freeFixed = "Then it stays open for %1\$s.",
        freeRange = "Then it stays open for %1\$s to %2\$s, depending on the app.",
        over = "Past your daily limit (%1\$s in one app or %2\$s in total): %3\$s.",
        overStep = "For every further %2\$s in that app (or %3\$s in total): +%1\$s.",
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
        assertEquals("3 questions to open an app", t.headline)
        assertEquals(
            listOf(
                "Then it stays open for 15 min.",
                "Past your daily limit (30 min in one app or 1 h 30 min in total): 6 questions.",
                "For every further 30 min in that app (or 1 h 30 min in total): +3 questions.",
            ),
            t.lines,
        )
    }

    @Test fun freeTimeRangeAcrossApps() {
        // YouTube gets 45 min by default, the rest 15
        val s = BlockerSnapshot(baseQuestions = 1)
        val t = dealText(Deal.of(s), en)
        assertEquals("1 question to open an app", t.headline)
        assertEquals("Then it stays open for 15 min to 45 min, depending on the app.", t.lines.first())
    }

    @Test fun minutesPerQuestionSummary() {
        val s = BlockerSnapshot(baseQuestions = 10, perQuestion = true, minutesPerQuestion = 5)
        assertEquals("Each answer earns 5 min of use (up to 3 h 0 min).", dealText(Deal.of(s), en).lines.first())
    }
}
