package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** Lines from Codex's third review, with its expected readings. Now: Wed 16 Dec 2026, 10:00. */
class CodexRound3ParserTest {
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)
    private data class W(val title: String, val due: String?, val repeat: String = Repeat.NONE, val detail: String = "", val place: String? = null)

    private val W2 = Repeat.EVERY_N_WEEKS
    private val cases = mapOf(
        "laundry every other wk" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every 2wks" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every 2 wks" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every 2weeks" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every otherr week" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every othet week" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry EVERY 0THER WEEK" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every otehr week" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "laundry every oter week" to W("laundry", "2026-12-16T00:00", W2, "2"),
        "payday BI-WEEKLY!" to W("payday", "2026-12-16T00:00", W2, "2"),
        "mow lawn every other weekend" to W("mow lawn", "2026-12-19T00:00", W2, "2:6,7"),
        "dentist every 3 mos" to W("dentist", "2026-12-16T00:00", Repeat.EVERY_N_MONTHS, "3"),
        "piano every 2 weeks on tue and thu 5pm" to W("piano", "2026-12-17T17:00", W2, "2:2,4"),
        "piano biweekly tue and thu 5pm" to W("piano", "2026-12-17T17:00", W2, "2:2,4"),
        "piano every other week mon and fri 5pm" to W("piano", "2026-12-18T17:00", W2, "2:1,5"),
        "piano EVERY OTHER TUE & THU 5pm" to W("piano", "2026-12-17T17:00", W2, "2:2,4"),
        "piano every 2nd Tue, Thu 5pm" to W("piano", "2026-12-17T17:00", W2, "2:2,4"),
        "piano every 2nd tue and thu today 5pm" to W("piano", "2026-12-17T17:00", W2, "2:2,4"),
        "piano every other sat tomorrow 9am" to W("piano", "2026-12-19T09:00", W2, "2:6"),
        "piano every other sat" to W("piano", "2026-12-19T00:00", W2, "2:6"),
        "piano every other wed 11am" to W("piano", "2026-12-16T11:00", W2, "2:3"),
        "piano every other wed 9am" to W("piano", "2026-12-23T09:00", W2, "2:3"),
        "piano every other sat at 9" to W("piano", "2026-12-19T09:00", W2, "2:6"),
        "class every 2nd tue and thu at 8" to W("class", "2026-12-17T08:00", W2, "2:2,4"),
        "pay rent jan 31 every 3 months" to W("pay rent", "2027-01-31T00:00", Repeat.EVERY_N_MONTHS, "3:31"),
        // Places
        "Look at Notes 5pm" to W("Look at Notes", "2026-12-16T17:00"),
        "good at Chess" to W("good at Chess", null),
        "be home at Least by 9" to W("be home at Least", "2026-12-16T21:00"),
        "look at the park 5pm" to W("look at the park", "2026-12-16T17:00"),
        "look at Work 5pm" to W("look at Work", "2026-12-16T17:00"),
        "work at full speed" to W("work at full speed", null),
        "arrive at a decision" to W("arrive at a decision", null),
        "start at the beginning" to W("start at the beginning", null),
        "look closely at notes 5pm" to W("look closely at notes", "2026-12-16T17:00"),
        "meet john at starbucks, at 3" to W("meet john", "2026-12-16T15:00", place = "Starbucks"),
        "dinner @ nopa, 7pm" to W("dinner", "2026-12-16T19:00", place = "Nopa"),
        "dinner @nopa 7pm" to W("dinner", "2026-12-16T19:00", place = "Nopa"),
        "coffee at starbucks!" to W("coffee", null, place = "Starbucks"),
        "meet john at starbucks." to W("meet john", null, place = "Starbucks"),
        "coffee at Blue bottle 9am" to W("coffee", "2026-12-17T09:00", place = "Blue Bottle"),
        "dinner at Cafe de Paris 7pm" to W("dinner", "2026-12-16T19:00", place = "Cafe de Paris"),
        "meet at Starbucks downtown 3pm" to W("meet", "2026-12-16T15:00", place = "Starbucks Downtown"),
        "meet john at starbucks with sam 3pm" to W("meet john with sam", "2026-12-16T15:00", place = "Starbucks"),
        "dinner @ nopa with friends 7pm" to W("dinner with friends", "2026-12-16T19:00", place = "Nopa"),
        "workout at 5 at the gym" to W("workout", "2026-12-16T17:00", place = "gym"),
        "meet at 5:30 at the park" to W("meet", "2026-12-16T17:30", place = "park"),
        "dinner at Mom's 7pm" to W("dinner", "2026-12-16T19:00", place = "Mom's"),
        "dinner at my place 7pm" to W("dinner", "2026-12-16T19:00", place = "My Place"),
        "meeting in the office 2pm" to W("meeting", "2026-12-16T14:00", place = "office"),
        "buy milk at the store 5pm" to W("buy milk", "2026-12-16T17:00", place = "store"),
        "coffee at a cafe 3pm" to W("coffee", "2026-12-16T15:00", place = "A Cafe")
    )

    @Test fun `codex round three lines`() {
        val wrong = cases.mapNotNull { (line, want) ->
            val r = QuickAddParser.parse(line, now)
            val got = W(r.title, r.dueAt?.toString(), r.repeatRule, r.repeatDetail, r.place)
            if (got == want) null else "\"$line\"\n   got  $got\n   want $want"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test fun `every three months from the 31st keeps the 31st`() {
        var t = LocalDateTime.of(2027, 1, 31, 9, 0)
        val seen = (1..3).map { t = Repeat.next(t, Repeat.EVERY_N_MONTHS, "3:31")!!; t.toLocalDate().toString() }
        assertEquals(listOf("2027-04-30", "2027-07-31", "2027-10-31"), seen)
        assertEquals("Every 3 months", Repeat.label(Repeat.EVERY_N_MONTHS, "3:31"))
        assertEquals("Every other year", Repeat.label(Repeat.EVERY_N_MONTHS, "24"))
        assertEquals("Every 3 years", Repeat.label(Repeat.EVERY_N_MONTHS, "36"))
    }
}
