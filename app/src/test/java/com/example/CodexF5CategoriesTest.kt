package com.example

import com.example.domain.engine.IcsCalendarImporter
import com.example.domain.reminders.CategoryClassifier
import org.junit.Assert.*
import org.junit.Test

class CodexF5CategoriesTest {
    @Test fun everydayTitlesAndImportedEvents() {
        val cases = mapOf("standup" to "Work", "client" to "Work", "meeting" to "Work",
            "dinner with friends" to "Relationship", "Origami" to "Essential", "run errands" to "Essential",
            "gym" to "Exercise", "run" to "Exercise", "yoga" to "Exercise")
        val actual = cases.keys.associateWith { CategoryClassifier.classify(it) }
        val feed = cases.keys.mapIndexed { i, title ->
            "BEGIN:VEVENT\nUID:$i\nDTSTART:20270402T090000Z\nDTEND:20270402T100000Z\nSUMMARY:$title\nEND:VEVENT"
        }.joinToString("\n")
        val imported = IcsCalendarImporter.toTaskBlocks(IcsCalendarImporter.parseIcs(feed), 0L, Long.MAX_VALUE)
        assertEquals(listOf(cases, cases), listOf(actual, imported.associate { it.title to it.category }))
    }
}
