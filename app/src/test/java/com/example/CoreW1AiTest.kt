package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.AiParsers
import com.example.domain.ai.AiPrompts
import com.example.domain.ai.PlanSlot
import com.example.domain.ai.PlanVerifier
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class CoreW1AiTest {
    @Test fun malformedIdsCannotSelectAnotherTask() {
        val output = """~~~json
            {"plan":[{"id":2.9,"start":"09:00"},{"id":1e40,"start":"08:00"},
            {"id":9007199254740993,"start":"12:00"},{"id":3,"start":"25:00"},
            {"id":"4","start":"10:00"}]} trailing prose"""
        assertEquals(listOf(PlanSlot(4, 600)), AiParsers.parsePlan(output))
        assertNull(AiParsers.parsePlan(output.substringBeforeLast("}")))
    }

    @Test fun fractionalFieldsAreDropped() {
        val proposal = AiParsers.parseSmartAdd(
            """{"kind":"reminder","duration":25.5,"repeat":"weekly","days":[1.2,4]}""",
            "Call Alex", LocalDateTime.of(2026, 1, 8, 8, 0)
        )!!
        assertEquals(60, proposal.durationMinutes)
        assertEquals("4", proposal.repeatDetail)
    }

    @Test fun invalidDurationsAndOverflowCannotBypassBounds() {
        val task = TaskBlockEntity(id = 1, title = "A", dateString = "2026-01-08",
            startTimeMinutes = 0, durationMinutes = 30)
        fun accepted(block: TaskBlockEntity) = PlanVerifier.verify(
            listOf(PlanSlot(1, 540)), emptyList(), listOf(block), 480, 570
        ).accepted.size
        assertEquals(1, accepted(task))
        assertEquals(0, accepted(task.copy(durationMinutes = 0)))
        assertEquals(0, accepted(task.copy(durationMinutes = Int.MAX_VALUE)))
        assertEquals(0, accepted(task.copy(travelTimeMinutes = Int.MAX_VALUE)))
    }

    @Test fun promptUsesParseableClockDigits() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val prompt = AiPrompts.planDay("2026-01-08", emptyList(), emptyList(), 480, 990, 480)
            assertTrue(prompt.contains("08:00-16:30"))
        } finally {
            Locale.setDefault(original)
        }
    }
}
