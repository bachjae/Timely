package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.AiAssistant
import com.example.domain.ai.AiParsers
import com.example.domain.ai.PlanSlot
import com.example.domain.ai.PlanVerifier
import com.example.domain.ai.TextGenerator
import com.example.domain.ai.TravelAdvisor
import com.example.domain.reminders.Repeat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class OnDeviceAiTest {

    // Thursday 8 January 2026, 10:00.
    private val now = LocalDateTime.of(2026, 1, 8, 10, 0)

    @Test fun `extracts json from fenced prose`() {
        val text = "Sure! Here it is:\n```json\n{\"title\":\"a {b}\",\"n\":1}\n```\nAnything else?"
        assertEquals("{\"title\":\"a {b}\",\"n\":1}", AiParsers.extractJsonObject(text))
        assertNull(AiParsers.extractJsonObject("no json here"))
        assertNull(AiParsers.parseObject("{broken"))
    }

    @Test fun `smart add reads an appointment with a place`() {
        val input = "Dentist at Bright Smile Clinic friday 3pm for 45 minutes"
        val out = """{"kind":"event","title":"Dentist","date":"2026-01-09","time":"15:00","duration":45,"place":"Bright Smile Clinic","mode":"drive","repeat":"none"}"""
        val p = AiParsers.parseSmartAdd(out, input, now)!!
        assertTrue(p.isEvent)
        assertEquals("Dentist", p.title)
        assertEquals(LocalDateTime.of(2026, 1, 9, 15, 0), p.dueAt)
        assertEquals(45, p.durationMinutes)
        assertEquals("Bright Smile Clinic", p.place)
        assertFalse(p.isSimple)
    }

    @Test fun `rule parser wins over the model on dates it recognised`() {
        val input = "Call mom tomorrow 5pm"
        // The model got the day wrong.
        val out = """{"kind":"reminder","title":"Call mom","date":"2026-01-12","time":"09:00"}"""
        val p = AiParsers.parseSmartAdd(out, input, now)!!
        assertEquals(LocalDateTime.of(2026, 1, 9, 17, 0), p.dueAt)
        assertTrue(p.isSimple)
    }

    @Test fun `invented places and titles are dropped`() {
        val input = "buy milk"
        val out = """{"kind":"reminder","title":"Grocery run to Costco","place":"Costco Wholesale"}"""
        val p = AiParsers.parseSmartAdd(out, input, now)!!
        assertNull(p.place)
        assertEquals("buy milk", p.title)
    }

    @Test fun `an event without a time stays a reminder`() {
        val out = """{"kind":"event","title":"Team offsite","date":"2026-02-01","time":null}"""
        val p = AiParsers.parseSmartAdd(out, "Team offsite feb 1", now)!!
        assertFalse(p.isEvent)
        assertTrue(p.isAllDay)
    }

    @Test fun `past and out of range values are rejected`() {
        val out = """{"kind":"event","title":"Gym","date":"2025-01-01","time":"25:99","duration":5000,"repeat":"weekly","days":[2,9,4]}"""
        val p = AiParsers.parseSmartAdd(out, "Gym", now)!!
        assertNull(p.dueAt)
        assertEquals(60, p.durationMinutes)
        assertEquals(Repeat.WEEKLY, p.repeatRule)
        assertEquals("2,4", p.repeatDetail)
    }

    private fun task(id: Long, start: Int, dur: Int, pinned: Boolean = false, travel: Int = 0, backlog: Boolean = false) =
        TaskBlockEntity(id = id, title = "T$id", dateString = "2026-01-08", startTimeMinutes = start, durationMinutes = dur,
            isPinned = pinned, travelTimeMinutes = travel, isBacklog = backlog)

    @Test fun `verifier keeps only valid placements`() {
        val fixed = listOf(task(1, 600, 60, pinned = true))            // 10:00-11:00
        val flexible = listOf(task(2, 0, 30, backlog = true), task(3, 0, 60, backlog = true), task(4, 0, 30, travel = 20, backlog = true), task(5, 0, 30, backlog = true))
        val slots = listOf(
            PlanSlot(2, 540),   // 9:00 ok
            PlanSlot(3, 630),   // overlaps the fixed block
            PlanSlot(4, 670),   // needs 20 min travel after 11:00 -> too early
            PlanSlot(5, 1300),  // past day end (21:30)
            PlanSlot(99, 800)   // unknown id
        )
        val out = PlanVerifier.verify(slots, fixed, flexible, 480, 1290)
        assertEquals(listOf(2L), out.accepted.map { it.id })
        assertFalse(out.accepted.single().isBacklog)
        assertEquals(setOf(3L, 4L, 5L), out.leftover.map { it.id }.toSet())
        assertEquals(4, out.rejected)
    }

    @Test fun `verifier respects travel and now`() {
        val fixed = listOf(task(1, 600, 60, pinned = true))
        val flexible = listOf(task(4, 0, 30, travel = 20, backlog = true), task(6, 0, 30, backlog = true))
        // 11:00 end + 10 min buffer + 20 min travel: 11:30 is the first valid start, as in the engine.
        val early = PlanVerifier.verify(listOf(PlanSlot(4, 680)), fixed, flexible, 480, 1290, earliestMinutes = 545)
        assertEquals(emptyList<Long>(), early.accepted.map { it.id })
        val out = PlanVerifier.verify(listOf(PlanSlot(4, 690), PlanSlot(6, 500)), fixed, flexible, 480, 1290, earliestMinutes = 545)
        assertEquals(listOf(4L), out.accepted.map { it.id })
    }

    @Test fun `verifier keeps the journey to a fixed block free`() {
        val fixed = listOf(task(1, 600, 60, pinned = true, travel = 30))   // leave 9:30 for 10:00
        val flexible = listOf(task(2, 0, 30, backlog = true))
        assertEquals(emptyList<Long>(), PlanVerifier.verify(listOf(PlanSlot(2, 560)), fixed, flexible, 480, 1290).accepted.map { it.id })
        // 9:00-9:30 plus its 10 min buffer runs into the 9:30 departure; 8:50 leaves room.
        assertEquals(emptyList<Long>(), PlanVerifier.verify(listOf(PlanSlot(2, 540)), fixed, flexible, 480, 1290).accepted.map { it.id })
        assertEquals(listOf(2L), PlanVerifier.verify(listOf(PlanSlot(2, 530)), fixed, flexible, 480, 1290).accepted.map { it.id })
    }

    @Test fun `plan day falls back to the engine for leftovers`() = runTest {
        val gen = TextGenerator { """{"plan":[{"id":2,"start":"09:00"},{"id":3,"start":"10:30"}]}""" }
        val fixed = listOf(task(1, 600, 60, pinned = true))
        val flexible = listOf(task(2, 0, 30, backlog = true), task(3, 0, 60, backlog = true))
        val plan = AiAssistant(gen).planDay("2026-01-08", fixed, flexible, emptyList(), 480, 1290, 480)!!
        assertEquals(1, plan.aiPlaced)
        assertEquals(1, plan.rejected)
        val placed = plan.result.filter { !it.isBacklog }
        assertEquals(540, placed.first { it.id == 2L }.startTimeMinutes)
        assertNotNull(placed.firstOrNull { it.id == 3L })
        // No overlaps in the final day.
        val sorted = placed.sortedBy { it.startTimeMinutes }
        sorted.zipWithNext().forEach { (a, b) -> assertTrue(a.startTimeMinutes + a.durationMinutes <= b.startTimeMinutes) }
        // Fixed and AI blocks keep their own pin flag.
        assertFalse(placed.first { it.id == 2L }.isPinned)
    }

    @Test fun `plan day returns null when the model is useless`() = runTest {
        val plan = AiAssistant { "I can't help with that." }.planDay("2026-01-08", emptyList(), listOf(task(2, 0, 30, backlog = true)), emptyList(), 480, 1290, 480)
        assertNull(plan)
    }

    @Test fun `travel facts find leave times and tight hops`() {
        val lunch = task(1, 720, 60).copy(title = "Lunch", travelTimeMinutes = 15)
        val gym = task(2, 790, 60).copy(title = "Gym", travelTimeMinutes = 20)
        val facts = TravelAdvisor.facts(listOf(lunch, gym), emptyMap(), nowMinutes = 600, bufferMinutes = 10)
        assertTrue(facts.contains(TravelAdvisor.Fact.Leave("Lunch", 695, 15, "DRIVING", false)))
        assertTrue(facts.contains(TravelAdvisor.Fact.Tight("Lunch", "Gym", 10)))
    }

    @Test fun `phrasing with invented times is rejected`() {
        val facts = listOf(TravelAdvisor.Fact.Leave("Lunch", 695, 15, "DRIVING", false))
        val good = TravelAdvisor.describe(facts.single())
        assertTrue(TravelAdvisor.acceptPhrasing(good, facts))
        assertFalse(TravelAdvisor.acceptPhrasing("Head out at 11:20 AM for lunch.", facts))
        assertFalse(TravelAdvisor.acceptPhrasing("Lunch is 45 min away.", facts))
    }

    @Test fun `travel brief falls back to the template`() = runTest {
        val facts = listOf(TravelAdvisor.Fact.Leave("Lunch", 695, 15, "DRIVING", false))
        val bad = AiAssistant { "Leave at 9:00 AM sharp!" }.travelBrief(facts, useModel = true)!!
        assertFalse(bad.byAi)
        assertEquals(TravelAdvisor.template(facts), bad.text)
        val off = AiAssistant { error("must not run") }.travelBrief(facts, useModel = false)!!
        assertFalse(off.byAi)
    }

    @Test fun `a model title that swaps a word is not used`() {
        val out = """{"kind":"reminder","title":"Call Bob"}"""
        assertEquals("Call Alice", AiParsers.parseSmartAdd(out, "Call Alice tomorrow at 9am", now)!!.title)
    }

    @Test fun `an answer without a kind falls through to the bundled model`() {
        assertNull(AiParsers.parseSmartAdd("{}", "Dentist tomorrow at 9am", now))
        assertNull(AiParsers.parseSmartAdd("""{"kind":"banana","title":"Dentist"}""", "Dentist tomorrow at 9am", now))
    }

    @Test fun `a repeating line stays a reminder so the repeat is kept`() {
        val out = """{"kind":"event","title":"Gym","time":"09:00","repeat":"daily"}"""
        val p = AiParsers.parseSmartAdd(out, "Gym every day at 9am", now)!!
        assertFalse(p.isEvent)
        assertEquals(Repeat.DAILY, p.repeatRule)
    }

    @Test fun `warnings are never reworded by the model`() = runTest {
        val facts = listOf(TravelAdvisor.Fact.Late("Lunch", 5))
        val brief = AiAssistant { "You're on time. No need to leave yet." }.travelBrief(facts, useModel = true)!!
        assertFalse(brief.byAi)
        assertEquals(TravelAdvisor.template(facts), brief.text)
    }

    @Test fun `rewording must keep the trip and its time and can't negate it`() {
        val lunch = TravelAdvisor.Fact.Leave("Lunch", 695, 15, "DRIVING", false)
        val gym = TravelAdvisor.Fact.Leave("Gym", 1000, 10, "WALKING", false)
        val t = com.example.domain.time.Dates.formatTime(695)
        val g = com.example.domain.time.Dates.formatTime(1000)
        assertTrue(TravelAdvisor.acceptPhrasing("Head out at $t for lunch.", listOf(lunch)))
        assertFalse(TravelAdvisor.acceptPhrasing("Head out soon for lunch.", listOf(lunch)))
        assertFalse(TravelAdvisor.acceptPhrasing("No need to leave at $t for lunch.", listOf(lunch)))
        // Two trips: the model could swap their times, so the engine's wording is kept.
        assertFalse(TravelAdvisor.acceptPhrasing("Leave at $g for lunch and at $t for the gym.", listOf(lunch, gym)))
    }

    @Test fun `short and numeric words must be typed in order`() {
        assertEquals("Call A", AiParsers.parseSmartAdd("""{"kind":"reminder","title":"Call B"}""", "Call A", now)!!.title)
        assertEquals("Buy 2 apples", AiParsers.parseSmartAdd("""{"kind":"reminder","title":"Buy 9 apples"}""", "Buy 2 apples", now)!!.title)
        assertEquals("Dentist", AiParsers.parseSmartAdd("""{"kind":"reminder","title":"Dentist"}""", "Dentist tomorrow at 9am", now)!!.title)
    }

    @Test fun `a plan that fails every check gives null without a fallback`() = runTest {
        val fixed = listOf(task(1, 600, 60, pinned = true))
        val gen = TextGenerator { """{"plan":[{"id":2,"start":"10:15"}]}""" }
        assertNull(AiAssistant(gen).planDay("2026-01-08", fixed, listOf(task(2, 0, 30, backlog = true)), emptyList(), 480, 1290, 480))
    }
}
