package app.momentmal

import app.momentmal.blocker.VacationRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VacationTest {
    private val today = LocalDate.of(2026, 12, 17)

    @Test fun coversBothEnds() {
        assertTrue(VacationRules.covers("2026-12-20", "2026-12-24", LocalDate.of(2026, 12, 20)))
        assertTrue(VacationRules.covers("2026-12-20", "2026-12-24", LocalDate.of(2026, 12, 24)))
        assertFalse(VacationRules.covers("2026-12-20", "2026-12-24", LocalDate.of(2026, 12, 25)))
        assertFalse(VacationRules.covers(null, null, today))
    }

    @Test fun plannedUntilItsLastDayThenFreeForTheNext() {
        assertTrue(VacationRules.planned("2026-12-17", today))
        assertTrue(VacationRules.planned("2027-01-05", today))
        assertFalse(VacationRules.planned("2026-12-16", today))
        assertFalse(VacationRules.planned(null, today))
    }

    @Test fun strictStartsTomorrowAtTheEarliest() {
        assertEquals(today.plusDays(1), VacationRules.earliestStart(today, strict = true))
        assertFalse(VacationRules.valid(today, today.plusDays(3), today, strict = true))
        assertTrue(VacationRules.valid(today.plusDays(1), today.plusDays(3), today, strict = true))
        assertTrue(VacationRules.valid(today, today, today, strict = false))
        assertFalse(VacationRules.valid(today.plusDays(3), today.plusDays(1), today, strict = false))
    }
}
