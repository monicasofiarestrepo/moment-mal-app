package app.momentmal

import app.momentmal.content.Catalog
import app.momentmal.content.Presenter
import app.momentmal.data.ReviewLogEntity
import app.momentmal.session.ItemKind
import app.momentmal.session.SessionEngine
import app.momentmal.session.SessionMode
import app.momentmal.srs.Fsrs
import app.momentmal.srs.Rating
import app.momentmal.study.CorrectCounts
import app.momentmal.study.RetirePolicy
import app.momentmal.study.RetireRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class RetireTest {
    private val catalog = Catalog.load { File(File("../../content"), it).readText() }
    private val presenter = Presenter(catalog)
    private val sd = catalog.byDeck.getValue("systemdesign")

    private fun engine(
        mode: SessionMode,
        muted: Set<String> = emptySet(),
        retire: RetirePolicy = RetirePolicy(),
        correct: Map<String, CorrectCounts> = emptyMap(),
        seed: Int = 5,
    ) = SessionEngine(
        catalog, presenter, Fsrs(), emptyMap(), mode, 0, rnd = Random(seed), clock = { 2_000_000_000_000L },
        muted = muted, retire = retire, correct = correct,
    )

    private fun drain(e: SessionEngine, max: Int = 500) = generateSequence { e.next() }.take(max).toList()

    @Test fun policyAllowsUntilThreshold() {
        val p = RetirePolicy(quizAfter = 3, cardAfter = 2)
        assertEquals(setOf(ItemKind.MCQ, ItemKind.FLIP), p.allowed(null))
        assertEquals(setOf(ItemKind.MCQ), p.allowed(CorrectCounts(quiz = 2, card = 2)))
        assertEquals(emptySet<ItemKind>(), p.allowed(CorrectCounts(quiz = 3, card = 5)))
        assertEquals(setOf(ItemKind.MCQ, ItemKind.FLIP), RetirePolicy().allowed(CorrectCounts(99, 99)))
    }

    @Test fun correctCountsOnlyGoodOrEasySplitByMode() {
        fun log(id: String, r: Rating, mode: ItemKind) = ReviewLogEntity(
            cardId = id, deckId = "d", sessionId = 1, rating = r.v, mode = mode.name,
            timestamp = 0, durationMs = 0, stabilityAfter = 0.0, masteryAfter = "NEU",
        )
        val c = RetireRules.correctCounts(
            listOf(
                log("a", Rating.GOOD, ItemKind.MCQ), log("a", Rating.AGAIN, ItemKind.MCQ),
                log("a", Rating.EASY, ItemKind.FLIP), log("a", Rating.HARD, ItemKind.FLIP),
                log("b", Rating.GOOD, ItemKind.FLIP),
            ),
        )
        assertEquals(CorrectCounts(quiz = 1, card = 1), c["a"])
        assertEquals(CorrectCounts(quiz = 0, card = 1), c["b"])
    }

    @Test fun steps() {
        assertEquals(1, RetireRules.stepUp(0))
        assertEquals(5, RetireRules.stepUp(3))
        assertEquals(0, RetireRules.stepDown(1))
        assertEquals(20, RetireRules.stepUp(20))
    }

    @Test fun mutedCardsNeverShowInDirectStudy() {
        val muted = sd.drop(1).map { it.id }.toSet()
        val served = drain(engine(SessionMode.Direct("systemdesign"), muted = muted)).map { it.card.id }
        assertTrue(served.isNotEmpty())
        assertTrue(served.none { it in muted })
    }

    @Test fun mutingMidSessionTakesEffect() {
        val e = engine(SessionMode.Direct("systemdesign"))
        val first = e.next()!!
        e.answer(first, Rating.AGAIN, 1000, 1) // would normally come back as a repeat
        e.mute(first.card.id)
        assertTrue(drain(e).none { it.card.id == first.card.id })
    }

    @Test fun fullyRetiredCardsDisappear() {
        val all = sd.associate { it.id to CorrectCounts(quiz = 1, card = 1) }
        assertNull(engine(SessionMode.Direct("systemdesign"), retire = RetirePolicy(1, 1), correct = all).next())
    }

    @Test fun retiredAsFlashcardStillComesAsQuiz() {
        val all = sd.associate { it.id to CorrectCounts(card = 2) }
        val items = drain(engine(SessionMode.Direct("systemdesign"), retire = RetirePolicy(cardAfter = 2), correct = all), 30)
        assertTrue(items.isNotEmpty())
        assertTrue(items.all { it.kind == ItemKind.MCQ })
    }

    @Test fun challengeNeverEndsEarlyEvenIfEverythingIsMuted() {
        val e = engine(SessionMode.Challenge(5), muted = catalog.cards.map { it.id }.toSet())
        repeat(5) {
            val item = e.next()
            assertFalse("challenge ran dry at $it", item == null)
            e.answer(item!!, Rating.GOOD, 1000, 1)
        }
        assertTrue(e.isComplete)
    }

    @Test fun correctAnswersAreCountedPerKind() {
        val e = engine(SessionMode.Direct("systemdesign"))
        val item = e.next()!!
        e.answer(item, Rating.GOOD, 1000, 1)
        val c = e.correctOf(item.card.id)
        assertEquals(1, if (item.kind == ItemKind.MCQ) c.quiz else c.card)
    }
}
