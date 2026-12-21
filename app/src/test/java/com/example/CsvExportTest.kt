package com.example

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.CsvExportManager
import com.example.domain.time.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class CsvExportTest {

    /** A strict little RFC 4180 reader: quoted fields may hold commas, quotes and newlines. */
    private fun rows(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < csv.length) {
            val c = csv[i]
            if (quoted) {
                if (c == '"' && csv.getOrNull(i + 1) == '"') { cell.append('"'); i++ }
                else if (c == '"') quoted = false
                else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(cell.toString()); cell.clear() }
                '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        return rows
    }

    private fun table(csv: String, section: String): List<Map<String, String>> {
        val all = rows(csv)
        val at = all.indexOfFirst { it.first().startsWith(section) }
        val header = all[at + 1]
        return all.drop(at + 2).takeWhile { it.size > 1 }.map { row ->
            assertEquals("column count of $row", header.size, row.size)
            header.zip(row).toMap()
        }
    }

    private val task = TaskBlockEntity(
        id = 7,
        title = "Plan \"Q1\", then\nreview",
        category = "Deep, Work",
        dateString = "2026-12-23",
        startTimeMinutes = 600,
        durationMinutes = 60,
        location = "=HYPERLINK(\"http://evil\")",
        originLocation = "@home",
        travelTimeMinutes = 20,
        travelMode = "DRIVING",
        calendarSource = "-x",
        travelSource = "ESTIMATED"
    )

    @Test fun `quotes commas and newlines survive and formulas are neutralised`() {
        val csv = CsvExportManager.generateProductivityCsv(
            listOf(task, task.copy(id = 8, title = "+1", location = "\tcmd", originLocation = "")),
            emptyList()
        )
        val (first, second) = table(csv, "--- SCHEDULED")
        assertEquals("Plan \"Q1\", then\nreview", first["Title"])
        assertEquals("Deep, Work", first["Category"])
        assertEquals("'=HYPERLINK(\"http://evil\")", first["Location"])
        assertEquals("'@home", first["Origin"])
        assertEquals("'-x", first["Source"])
        assertEquals("ESTIMATED", first["Travel Source"])
        assertEquals("09:40", first["Departure Time"])
        assertEquals("'+1", second["Title"])
        assertEquals("'\tcmd", second["Location"])
    }

    @Test fun `habit streaks come from the completed dates, not the stored tap count`() {
        val habit = HabitEntity(
            id = 1, title = "Read", currentStreak = 9, bestStreak = 9,
            completedDatesCsv = "2020-01-01,2020-01-02,,2020-01-02, "
        )
        val csv = CsvExportManager.generateProductivityCsv(emptyList(), listOf(habit))
        val row = table(csv, "--- HABIT").single()
        assertEquals("0", row["Current Streak"])
        assertEquals("2", row["Best Streak"])
        assertEquals("2", row["Completed Days Total"])
        assertTrue(csv.contains("=== TIMELY"))
    }

    @Test fun `minute of day means wall clock time on both DST days`() {
        val zone = ZoneId.of("America/New_York")
        fun at(text: String) = Instant.parse(text).toEpochMilli()
        // Spring forward 2026-03-08: 09:00 is 13:00Z. Fall back 2026-11-01: 09:00 is 14:00Z.
        assertEquals(at("2026-03-08T13:00:00Z"), Dates.toMillis("2026-03-08", 540, zone))
        assertEquals(at("2026-11-01T14:00:00Z"), Dates.toMillis("2026-11-01", 540, zone))
        assertEquals(at("2026-11-02T05:00:00Z"), Dates.toMillis("2026-11-01", 1440, zone))
    }
}
