package app.momentmal

import app.momentmal.blocker.LimitRules
import app.momentmal.blocker.WebRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RulesTest {
    private val min = 60_000L
    private val h = 60 * min

    @Test fun questionsWithinLimit() {
        assertEquals(LimitRules.Demand(10, 0), LimitRules.demand(10 * min, 50 * min, 30 * min, 90 * min))
        assertEquals(10, LimitRules.demand(30 * min, 90 * min, 30 * min, 90 * min).required) // exactly at limit
    }

    @Test fun questionsOverLimit() {
        assertEquals(20, LimitRules.demand(31 * min, 31 * min, 30 * min, 90 * min).required)
        // extra questions per further app limit (30 min): 4 h 30 over = 9 × 30 min → 20 + 10×9
        assertEquals(110, LimitRules.demand(30 * min + 4 * h + 30 * min, 0, 30 * min, 90 * min).required)
        // with a 30-min limit: at 60 min +1 step, at 90 min +2 steps
        assertEquals(20, LimitRules.demand(59 * min, 0, 30 * min, 90 * min).required)
        assertEquals(30, LimitRules.demand(60 * min, 0, 30 * min, 90 * min).required)
        assertEquals(40, LimitRules.demand(90 * min, 0, 30 * min, 90 * min).required)
        // total limit counts in steps of the total limit (90 min): 2 h over = 1 step
        val d = LimitRules.demand(10 * min, 90 * min + 2 * h, 30 * min, 90 * min)
        assertEquals(30, d.required)
        assertEquals(2 * h, d.overMs)
    }

    @Test fun configurableBaseScales() {
        assertEquals(5, LimitRules.demand(0, 0, 30 * min, 90 * min, base = 5).required)
        // over the limit: 2 × base, + base per further app limit (4 h over = 8 × 30 min)
        assertEquals(10, LimitRules.demand(31 * min, 0, 30 * min, 90 * min, base = 5).required)
        assertEquals(50, LimitRules.demand(30 * min + 4 * h + 1, 0, 30 * min, 90 * min, base = 5).required)
    }

    @Test fun hostParsing() {
        assertEquals("instagram.com", WebRules.hostOf("https://www.instagram.com/p/abc?igsh=1"))
        assertEquals("instagram.com", WebRules.hostOf("instagram.com/reel/xyz"))
        assertEquals("facebook.com", WebRules.match(WebRules.hostOf("m.facebook.com")!!, setOf("facebook.com")))
        assertEquals("vm.tiktok.com", WebRules.hostOf("vm.tiktok.com/ZM123/"))
        assertNull(WebRules.hostOf("rezept lasagne"))
        assertNull(WebRules.hostOf("localhost"))
        assertNull(WebRules.hostOf(""))
    }

    @Test fun domainMatching() {
        val blocked = setOf("tiktok.com", "x.com", "instagram.com")
        assertEquals("tiktok.com", WebRules.match("vm.tiktok.com", blocked))
        assertEquals("x.com", WebRules.match("x.com", blocked))
        assertNull(WebRules.match("box.com", blocked)) // not a suffix match on "x.com"
        assertNull(WebRules.match("google.com", blocked))
    }

    @Test fun overLimitQuestionsAreConfigurable() {
        val h = 60 * 60_000L
        // fewer than usual once over the limit, nothing extra per 2 h
        assertEquals(5, LimitRules.demand(2 * h, 0, h, 10 * h, base = 10, overQuestions = 5, extraPerBlock = 0).required)
        assertEquals(5, LimitRules.demand(9 * h, 0, h, 10 * h, base = 10, overQuestions = 5, extraPerBlock = 0).required)
        // custom step: 12 over, +3 for every further 1 h (the app limit): 2 h over → +6
        assertEquals(18, LimitRules.demand(3 * h + 1, 0, h, 10 * h, base = 10, overQuestions = 12, extraPerBlock = 3).required)
        // within limits the base still applies
        assertEquals(10, LimitRules.demand(0, 0, h, 10 * h, base = 10, overQuestions = 1, extraPerBlock = 0).required)
        // defaults: 2 × base, + base per further limit
        assertEquals(40, LimitRules.demand(3 * h + 1, 0, h, 10 * h, base = 10).required)
    }
}
