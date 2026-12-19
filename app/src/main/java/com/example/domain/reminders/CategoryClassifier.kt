package com.example.domain.reminders

/** Local, deterministic category suggestions for tasks and events. */
object CategoryClassifier {
    private val signals = mapOf(
        "Exercise" to listOf(
            "gym", "workout", "work out", "run(?:ning)?", "yoga", "swim(?:ming)?",
            "lift(?:ing)?", "pilates", "climb(?:ing)?", "hik(?:e|ing)", "soccer practice", "fitness",
            "basketball", "tennis", "football", "cycling", "bike ride", "spin class", "crossfit", "boxing"
        ),
        "Health" to listOf(
            "doctor", "dentist", "therap(?:y|ies)", "med", "medication", "pharmac(?:y|ies)",
            "check[ -]?up", "sleep(?:ing)?", "hospital", "clinic", "meditate"
        ),
        "Home" to listOf(
            "grocer(?:y|ies)", "laundry", "clean(?:ing)?", "rent", "(?-i:bills?)", "pay (?:the )?bill", "walk the dog", "dish(?:es)?",
            "cook(?:ing)?", "plumber"
        ),
        "Relationship" to listOf(
            "mom", "mum", "dad", "(?<!due )date", "(?:breakfast|brunch|lunch|coffee|drinks|dinner) (?:with|w/) [\\p{L}’-]+", "birthday",
            "wedding", "part(?:y|ies)", "friend", "call (?!(?:the|a|an|back|about)\\b)[\\p{L}’-]+"
        ),
        "Work" to listOf(
            "meeting", "stand[ -]?up", "sync", "client", "e-?mail", "report", "interview",
            "presentation", "office"
        ),
        "Deep Work" to listOf(
            "stud(?:y|ies|ying)", "writ(?:e|ing)", "cod(?:e|ing)", "design(?:ing)?",
            "research(?:ing)?", "focus(?:ing)?", "thesis", "deep work", "class", "lecture", "homework", "exam"
        ),
        "Essential" to listOf("pay", "renew passport", "dmv", "tax(?:es)?", "appointment", "errand",
            "run errands", "pick up kids", "haircut", "vet", "flight", "airport")
    ).mapValues { (_, patterns) -> patterns.map { Regex("""(?i)\b(?:$it)s?\b""") } }

    private fun normalize(text: String) = text.replace(Regex("\\s+"), " ")

    /** Scores distinct signals, breaking ties by first occurrence in the title. */
    fun classify(title: String, place: String = ""): String {
        val task = normalize(title)
        val location = normalize(place)
        var best = "Essential"
        var bestScore = 0
        var earliest = Int.MAX_VALUE
        for ((category, patterns) in signals) {
            var first = Int.MAX_VALUE
            val score = patterns.map { pattern ->
                val hit = pattern.find(task)
                if (hit != null) first = minOf(first, hit.range.first)
                when {
                    hit == null -> if (pattern.containsMatchIn(location)) 2 else 0
                    hit.value.startsWith("call ", ignoreCase = true) -> 1
                    ' ' in hit.value -> 5
                    category == "Essential" -> 1
                    else -> 3
                }
            }.sum()
            if (score > bestScore || (score == bestScore && first < earliest)) {
                best = category
                bestScore = score
                earliest = first
            }
        }
        return best
    }
}
