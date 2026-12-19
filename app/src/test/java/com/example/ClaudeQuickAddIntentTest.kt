package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/** Lines people really type, and what each must become. "Now" is Wednesday 16 Dec 2026, 10:00. */
class ClaudeQuickAddIntentTest {
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)

    private data class Want(
        val title: String, val due: String?, val event: Boolean,
        val place: String? = null, val repeat: String = Repeat.NONE, val days: String = "", val minutes: Int? = null
    )

    private val cases = mapOf(
        "gym at 6" to Want("gym", "2026-12-16T18:00", true),
        "Gym tmrw 7am" to Want("Gym", "2026-12-17T07:00", true),
        "lunch w/ sam fri noon at Joe's" to Want("lunch w/ sam", "2026-12-18T12:00", true, place = "Joe's"),
        "call mom at 5" to Want("call mom", "2026-12-16T17:00", false),
        "pick up kids at 3:30" to Want("pick up kids", "2026-12-16T15:30", false),
        "haircut thursday at 4" to Want("haircut", "2026-12-17T16:00", true),
        "movie at 8pm" to Want("movie", "2026-12-16T20:00", true),
        "run 5k tomorrow morning" to Want("run 5k", "2026-12-17T09:00", true),
        "submit report by 5pm" to Want("submit report", "2026-12-16T17:00", false),
        "take meds every day 9pm" to Want("take meds", "2026-12-16T21:00", false, repeat = Repeat.DAILY),
        "birthday party sat 2pm" to Want("birthday party", "2026-12-19T14:00", true),
        "sat exam prep" to Want("sat exam prep", null, false),
        "class 9-10:15am mon wed" to Want("class", "2026-12-21T09:00", true, repeat = Repeat.WEEKLY, days = "1,3", minutes = 75),
        "drop car at mechanic tomorrow 8am" to Want("drop car", "2026-12-17T08:00", true, place = "mechanic"),
        "remind me to go to the gym at 6pm" to Want("go to the gym", "2026-12-16T18:00", false),
        "team sync tomorrow 2pm for 30 min" to Want("team sync", "2026-12-17T14:00", true, minutes = 30),
        "Standup 9:00" to Want("Standup", "2026-12-17T09:00", true),
        "yoga every tue thu 7am" to Want("yoga", "2026-12-17T07:00", true, repeat = Repeat.WEEKLY, days = "2,4"),
        "standup every wednesday 9am" to Want("standup", "2026-12-23T09:00", true, repeat = Repeat.WEEKLY, days = "3"),
        "pay rent on the 31st" to Want("pay rent", "2026-12-31T00:00", false)
    )

    @Test fun `everyday lines read the way they were meant`() {
        val wrong = cases.mapNotNull { (line, want) ->
            val r = QuickAddParser.parse(line, now)
            val got = Want(r.title, r.dueAt?.toString(), r.isEvent, r.place, r.repeatRule, r.repeatDetail,
                if (want.minutes == null) null else r.durationMinutes)
            if (got == want) null else "\"$line\"\n   got  $got\n   want $want"
        }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test fun `a passed morning hour today moves to the evening, an afternoon hour stays`() {
        val evening = LocalDateTime.of(2026, 12, 16, 19, 0)
        assertEquals(LocalDateTime.of(2026, 12, 17, 17, 0), QuickAddParser.parse("call at 5", evening).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 16, 21, 0), QuickAddParser.parse("gym at 9", now).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 17, 16, 0), QuickAddParser.parse("haircut thursday at 4", evening).dueAt)
    }
}
