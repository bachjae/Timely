package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/** "every other week" (and typos of it) repeats; "at starbucks" tags a place. Now: Wed 16 Dec 2026, 10:00. */
class ClaudeRepeatAndPlaceTest {
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)

    private val repeats = mapOf(
        "team lunch every other week" to (Repeat.EVERY_N_WEEKS to "2"),
        "laundry every 9ther week" to (Repeat.EVERY_N_WEEKS to "2"),
        "clean bathroom every othr week" to (Repeat.EVERY_N_WEEKS to "2"),
        "payday biweekly" to (Repeat.EVERY_N_WEEKS to "2"),
        "book club fortnightly" to (Repeat.EVERY_N_WEEKS to "2"),
        "call grandma every 2 weeks" to (Repeat.EVERY_N_WEEKS to "2"),
        "1:1 Every Three Weeks" to (Repeat.EVERY_N_WEEKS to "3"),
        "water plants every other day" to (Repeat.EVERY_N_DAYS to "2"),
        "stretch every 3 days" to (Repeat.EVERY_N_DAYS to "3"),
        "haircut every other month" to (Repeat.EVERY_N_MONTHS to "2"),
        "dentist every 6 months" to (Repeat.EVERY_N_MONTHS to "6"),
        "taxes quarterly" to (Repeat.EVERY_N_MONTHS to "3"),
        "passport check every 2 years" to (Repeat.EVERY_N_MONTHS to "24"),
        "swim every other monday 7am" to (Repeat.EVERY_N_WEEKS to "2:1"),
        "piano every 2nd tue and thu 5pm" to (Repeat.EVERY_N_WEEKS to "2:2,4")
    )

    @Test fun `every other week and friends repeat`() {
        val wrong = repeats.mapNotNull { (line, want) ->
            val r = QuickAddParser.parse(line, now)
            if (r.repeatRule to r.repeatDetail == want) null else "\"$line\" got ${r.repeatRule}/${r.repeatDetail} title='${r.title}'"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertEquals("laundry", QuickAddParser.parse("laundry every 9ther week", now).title)
    }

    @Test fun `every other monday starts on the next monday and skips a week`() {
        val r = QuickAddParser.parse("swim every other monday 7am", now)
        assertEquals(LocalDateTime.of(2026, 12, 21, 7, 0), r.dueAt)
        assertEquals(LocalDateTime.of(2027, 1, 4, 7, 0), Repeat.next(r.dueAt!!, r.repeatRule, r.repeatDetail))
    }

    @Test fun `every other tue and thu alternates weeks`() {
        val r = QuickAddParser.parse("piano every 2nd tue and thu 5pm", now)
        assertEquals(LocalDateTime.of(2026, 12, 17, 17, 0), r.dueAt) // Thu this week
        val n1 = Repeat.next(r.dueAt!!, r.repeatRule, r.repeatDetail)!!
        assertEquals(LocalDateTime.of(2026, 12, 29, 17, 0), n1) // Tue, two weeks on
        assertEquals(LocalDateTime.of(2026, 12, 31, 17, 0), Repeat.next(n1, r.repeatRule, r.repeatDetail))
    }

    @Test fun `plain every other week steps two weeks, months step months`() {
        val t = LocalDateTime.of(2026, 12, 16, 9, 0)
        assertEquals(t.plusWeeks(2), Repeat.next(t, Repeat.EVERY_N_WEEKS, "2"))
        assertEquals(t.plusMonths(3), Repeat.next(t, Repeat.EVERY_N_MONTHS, "3"))
    }

    @Test fun `labels read naturally`() {
        assertEquals("Every other week", Repeat.label(Repeat.EVERY_N_WEEKS, "2"))
        assertEquals("Every 3 weeks", Repeat.label(Repeat.EVERY_N_WEEKS, "3"))
        assertEquals("Every other week on Mon, Wed", Repeat.label(Repeat.EVERY_N_WEEKS, "2:1,3"))
        assertEquals("Every other day", Repeat.label(Repeat.EVERY_N_DAYS, "2"))
    }

    private val places = mapOf(
        "meet john at starbucks at 3" to "Starbucks",
        "coffee at blue bottle tomorrow 9am" to "Blue Bottle",
        "study at the library 4pm" to "library",
        "dinner @ nopa 7pm" to "Nopa",
        "gym at 6" to null,
        "Look at notes 5pm" to null,
        "call mom at 5" to null,
        "be home at least by 9" to null,
        "standup at noon" to null
    )

    @Test fun `places typed in lower case are tagged`() {
        val wrong = places.mapNotNull { (line, want) ->
            val r = QuickAddParser.parse(line, now)
            if (r.place == want) null else "\"$line\" got place=${r.place} title='${r.title}' due=${r.dueAt}"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertEquals("meet john", QuickAddParser.parse("meet john at starbucks at 3", now).title)
        assertNull(QuickAddParser.parse("Look at notes 5pm", now).place)
    }
}

class ClaudeMonthEndRepeatTest {
    @Test fun `monthly from the 31st returns to the 31st`() {
        val r = QuickAddParser.parse("pay rent jan 31 monthly", LocalDateTime.of(2026, 12, 16, 10, 0))
        assertEquals("31", r.repeatDetail)
        var t = r.dueAt!!
        val seen = (1..3).map { t = Repeat.next(t, r.repeatRule, r.repeatDetail)!!; t.toLocalDate().toString() }
        assertEquals(listOf("2027-02-28", "2027-03-31", "2027-04-30"), seen)
    }

    @Test fun `yearly on feb 29 returns to feb 29 in leap years`() {
        var t = LocalDateTime.of(2028, 2, 29, 9, 0)
        val seen = (1..4).map { t = Repeat.next(t, Repeat.YEARLY, "29")!!; t.toLocalDate().toString() }
        assertEquals("2032-02-29", seen.last())
        assertEquals(LocalDateTime.of(2027, 3, 15, 9, 0), Repeat.next(LocalDateTime.of(2027, 2, 15, 9, 0), Repeat.MONTHLY, ""))
    }
}
