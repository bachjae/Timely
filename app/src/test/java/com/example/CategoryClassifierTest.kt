package com.example

import com.example.domain.reminders.CategoryClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryClassifierTest {
    private fun checkTitles(category: String, vararg titles: String) {
        titles.forEach { assertEquals(it, category, CategoryClassifier.classify(it)) }
    }

    @Test fun categories() {
        checkTitles("Exercise", "gym", "GYM", "workouts", "running", "yoga", "swimming",
            "lift", "pilates", "climbing", "hike", "soccer practice")
        checkTitles("Health", "doctor", "dentist appointment", "therapy", "meds",
            "pharmacy", "check-up", "sleep")
        checkTitles("Home", "groceries", "laundry", "clean", "pay rent", "bills",
            "dishes", "cooking", "call plumber")
        checkTitles("Relationship", "mom", "mum", "dad", "date", "dinner with Sam",
            "birthday", "call Alex", "wedding", "parties", "friends")
        checkTitles("Work", "meetings", "stand-up", "sync", "call client", "emails",
            "report", "interview", "presentation", "office")
        checkTitles("Deep Work", "study", "writing", "coding", "design", "research",
            "focus", "thesis", "deep work")
        checkTitles("Essential", "pay", "renew passport", "DMV", "taxes", "appointment",
            "errands", "pick up kids")
    }

    @Test fun ambiguityAndBoundaries() {
        checkTitles("Essential", "", "Buy milk", "update parent", "brunch", "gymnasium",
            "billboard")
        checkTitles("Deep Work", "deep work meeting")
        assertEquals("Exercise", CategoryClassifier.classify("Session", "Planet Fitness"))
        assertEquals("Health", CategoryClassifier.classify("Appointment", "clinic"))
        assertEquals("Exercise", CategoryClassifier.classify("gym", "office"))
    }

    @Test fun classificationExamples() {
        val examples = mapOf(
            "Exercise" to listOf("gym with mom", "basketball", "tennis", "football", "cycling",
                "bike ride", "spin class", "crossfit", "boxing"),
            "Health" to listOf("meditate", "dentist", "doctor", "therapy"),
            "Home" to listOf("walk the dog", "bill", "bills", "pay Bill", "pay the Bills"),
            "Relationship" to listOf("call Bill", "lunch with Jo", "coffee with Sam", "mom at gym"),
            "Work" to listOf("work on report", "meeting design", "client", "standup"),
            "Deep Work" to listOf("class", "lecture", "homework", "exam", "design meeting"),
            "Essential" to listOf("run errands", "due date", "update", "haircut", "vet",
                "flight", "airport", "unknown", "Bill")
        )
        examples.forEach { (category, titles) -> checkTitles(category, *titles.toTypedArray()) }
    }
}
