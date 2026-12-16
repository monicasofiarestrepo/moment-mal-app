package app.momentmal

import app.momentmal.content.Catalog
import app.momentmal.content.Presenter
import app.momentmal.session.SessionEngine
import app.momentmal.session.SessionMode
import app.momentmal.srs.Fsrs
import app.momentmal.srs.Rating
import app.momentmal.study.TopicLevel
import app.momentmal.study.TopicWeightRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class TopicWeightsTest {
    private val manifest = mapOf("deutsch" to 0.7, "systemdesign" to 0.075, "interview" to 0.075, "dev" to 0.075, "pm" to 0.075)

    @Test fun defaultsAreTheManifestWeights() {
        val w = TopicWeightRules.effective(manifest, emptyMap())
        assertEquals(manifest, w)
        val pct = TopicWeightRules.percentages(w)
        assertEquals(100, pct.values.sum())
        assertEquals(70, pct["deutsch"])
        assertTrue(pct.filterKeys { it != "deutsch" }.values.all { it in 7..8 })
    }

    @Test fun levelsScaleTheManifestWeight() {
        val w = TopicWeightRules.effective(manifest, mapOf("deutsch" to TopicLevel.LESS, "pm" to TopicLevel.LOTS, "dev" to TopicLevel.OFF))
        assertEquals(0.35, w.getValue("deutsch"), 1e-9)
        assertEquals(0.3, w.getValue("pm"), 1e-9)
        assertEquals(0.0, w.getValue("dev"), 1e-9)
        val shares = TopicWeightRules.shares(w)
        assertEquals(1.0, shares.values.sum(), 1e-9)
        assertEquals(0.35 / 0.8, shares.getValue("deutsch"), 1e-9)
        assertEquals(0.0, shares.getValue("dev"), 1e-9)
        val pct = TopicWeightRules.percentages(w)
        assertEquals(100, pct.values.sum())
        assertEquals(0, pct["dev"])
        assertEquals(44, pct["deutsch"]) // 43.75 → largest remainder gets the extra point
    }

    @Test fun percentagesAlwaysAddUpTo100() {
        val three = mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0)
        assertEquals(100, TopicWeightRules.percentages(three).values.sum())
        assertEquals(listOf(33, 33, 34), TopicWeightRules.percentages(three).values.sorted())
        assertEquals(mapOf("a" to 0, "b" to 0), TopicWeightRules.percentages(mapOf("a" to 0.0, "b" to 0.0)))
    }

    @Test fun lastTopicCannotBeSwitchedOff() {
        val levels = manifest.keys.filter { it != "pm" }.associateWith { TopicLevel.OFF }
        assertFalse(TopicWeightRules.canSet(manifest, levels, "pm", TopicLevel.OFF))
        assertTrue(TopicWeightRules.canSet(manifest, levels, "pm", TopicLevel.LESS))
        assertTrue(TopicWeightRules.canSet(manifest, emptyMap(), "deutsch", TopicLevel.OFF))
    }

    @Test fun pickNeverChoosesZeroWeight() {
        val weights = listOf(0.0, 1.0, 0.0, 3.0, 0.0)
        for (i in 0 until 1000) {
            val idx = TopicWeightRules.pick(weights, i / 1000.0)
            assertTrue(idx == 1 || idx == 3)
        }
        assertEquals(1, TopicWeightRules.pick(weights, 0.0))
        assertEquals(3, TopicWeightRules.pick(weights, 0.999999))
        assertEquals(-1, TopicWeightRules.pick(listOf(0.0, 0.0), 0.5))
    }

    // ------------------------------------------------------------ deck selection in the engine

    private val catalog = Catalog.load { File(File("../../content"), it).readText() }
    private val presenter = Presenter(catalog)

    private fun engine(mode: SessionMode, weights: Map<String, Double>, seed: Int) =
        SessionEngine(catalog, presenter, Fsrs(), emptyMap(), mode, 0, rnd = Random(seed), clock = { 2_000_000_000_000L }, deckWeights = weights)

    @Test fun zeroWeightExcludesTheDeck() {
        val weights = TopicWeightRules.effective(
            catalog.decks.associate { it.id to it.weight },
            mapOf("deutsch" to TopicLevel.OFF, "pm" to TopicLevel.OFF),
        )
        for (mode in listOf(SessionMode.Challenge(10), SessionMode.Direct(null))) repeat(50) { seed ->
            val e = engine(mode, weights, seed)
            repeat(10) {
                val item = e.next()!!
                assertTrue("${item.card.deckId} is off", item.card.deckId != "deutsch" && item.card.deckId != "pm")
                e.answer(item, Rating.GOOD, 1000, 1)
            }
        }
    }

    @Test fun overridesChangeTheMix() {
        // German normally ~54 %; with the others at "a lot" and every German deck at "less" it drops well below half
        val weights = TopicWeightRules.effective(
            catalog.decks.associate { it.id to it.weight },
            catalog.decks.associate { it.id to if (it.id.startsWith("deutsch")) TopicLevel.LESS else TopicLevel.LOTS },
        )
        var de = 0; var total = 0
        repeat(200) { seed ->
            val e = engine(SessionMode.Challenge(10), weights, seed)
            repeat(10) { e.next()?.let { total++; if (it.card.deckId.startsWith("deutsch")) de++ } }
        }
        val share = de.toDouble() / total
        assertTrue("deutsch share $share", share in 0.08..0.20) // expected 0.54×0.5 / (0.27 + 0.46×4) ≈ 0.13
    }

    @Test fun pickedDeckStillHonoursExplicitDeckStudy() {
        val weights = mapOf("deutsch" to 0.0)
        val e = engine(SessionMode.Direct("deutsch"), weights, 1)
        assertEquals("deutsch", e.next()!!.card.deckId)
    }
}
