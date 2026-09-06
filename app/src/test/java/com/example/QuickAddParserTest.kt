package com.example

import com.example.domain.quickadd.QuickAddParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quick-add line.
 *
 * Heavy on the cases where the parser must *refuse* to guess. A missing time is a visible gap the
 * user fixes in a second; a wrong one looks exactly like a right one until the morning it matters.
 */
class QuickAddParserTest {

    private val today = "2026-09-05" // a Saturday

    private fun parse(input: String, nowMinutes: Int = -1) =
        QuickAddParser.parse(input, today, nowMinutes)

    @Test
    fun `a name, a time and a length`() {
        val parsed = parse("gym 7pm 1h")

        assertEquals("gym", parsed.title)
        assertEquals(19 * 60, parsed.startMinutes)
        assertEquals(60, parsed.durationMinutes)
    }

    @Test
    fun `a name alone leaves the time for the scheduler`() {
        val parsed = parse("write the report")

        assertEquals("write the report", parsed.title)
        assertNull("a time nobody gave must not be invented", parsed.startMinutes)
        assertNull(parsed.durationMinutes)
        assertEquals(today, parsed.dateString)
    }

    @Test
    fun `a bare number is a word, not a time`() {
        val parsed = parse("read chapter 7")

        assertEquals("read chapter 7", parsed.title)
        assertNull(parsed.startMinutes)
    }

    @Test
    fun `at makes a bare number a time`() {
        val parsed = parse("standup at 9")

        assertEquals("standup", parsed.title)
        assertEquals(9 * 60, parsed.startMinutes)
    }

    @Test
    fun `at keeps its place in a title when nothing time-like follows`() {
        val parsed = parse("lunch at nandos")

        assertEquals("lunch at nandos", parsed.title)
        assertNull(parsed.startMinutes)
    }

    @Test
    fun `a twenty-four hour clock`() {
        assertEquals(14 * 60 + 30, parse("call 14:30").startMinutes)
    }

    @Test
    fun `a range gives both a start and a length`() {
        val parsed = parse("deep work 9-11")

        assertEquals("deep work", parsed.title)
        assertEquals(9 * 60, parsed.startMinutes)
        assertEquals(120, parsed.durationMinutes)
    }

    @Test
    fun `a range states its meridiem once and means it for both ends`() {
        val parsed = parse("meeting 2-4pm")

        assertEquals(14 * 60, parsed.startMinutes)
        assertEquals(120, parsed.durationMinutes)
    }

    @Test
    fun `tomorrow`() {
        val parsed = parse("dentist tomorrow 2:30pm")

        assertEquals("dentist", parsed.title)
        assertEquals("2026-09-06", parsed.dateString)
        assertEquals(14 * 60 + 30, parsed.startMinutes)
    }

    @Test
    fun `a weekday resolves to the next one, counting today`() {
        // The 5th is a Saturday, so "saturday" means today rather than a week away.
        assertEquals(today, parse("gym saturday").dateString)
        assertEquals("2026-09-07", parse("gym monday").dateString)
    }

    @Test
    fun `a time that has already gone means tomorrow`() {
        val parsed = parse("gym 7am", nowMinutes = 9 * 60)

        assertEquals("2026-09-06", parsed.dateString)
        assertEquals(7 * 60, parsed.startMinutes)
    }

    @Test
    fun `a stated day is never overridden by the clock`() {
        val parsed = parse("gym today 7am", nowMinutes = 9 * 60)

        assertEquals(today, parsed.dateString)
    }

    @Test
    fun `durations in every shape people write them`() {
        assertEquals(30, parse("email 30m").durationMinutes)
        assertEquals(45, parse("email 45min").durationMinutes)
        assertEquals(120, parse("email 2h").durationMinutes)
        assertEquals(90, parse("email 1h30").durationMinutes)
        assertEquals(90, parse("email 1.5h").durationMinutes)
    }

    @Test
    fun `tonight sets both the day and a sensible hour`() {
        val parsed = parse("call mum tonight")

        assertEquals("call mum", parsed.title)
        assertEquals(today, parsed.dateString)
        assertEquals(19 * 60, parsed.startMinutes)
    }

    @Test
    fun `the category is inferred from the name`() {
        assertEquals("Exercise", parse("gym 7pm").category)
    }

    @Test
    fun `an impossible hour is not a time`() {
        val parsed = parse("read at 25")

        assertEquals("read at 25", parsed.title)
        assertNull("hour 25 taken modulo 24 would silently become 1am", parsed.startMinutes)
    }

    @Test
    fun `a range crossing noon reads forwards, not backwards`() {
        val parsed = parse("workshop 11-1")

        assertEquals(11 * 60, parsed.startMinutes)
        assertEquals(120, parsed.durationMinutes)
    }

    @Test
    fun `an empty line is not usable`() {
        assertTrue(!parse("").isUsable)
        assertTrue(!parse("   7pm   ").isUsable)
    }

    @Test
    fun `everything at once`() {
        val parsed = parse("physio appointment tomorrow at 10:15 45m")

        assertEquals("physio appointment", parsed.title)
        assertEquals("2026-09-06", parsed.dateString)
        assertEquals(10 * 60 + 15, parsed.startMinutes)
        assertEquals(45, parsed.durationMinutes)
    }
}
