package com.example

/*
 * Main phrase table for quick add. Expectations come from the written conventions, not from any
 * implementation. "now" is Wednesday 2026-12-16 10:30; saved places are Home, Office, North Studio.
 *
 * due: "2026-12-17" = all day, "2026-12-17 09:00" = timed, null = no date, SKIP = not scored.
 * title / place = SKIP: not scored. category = null: not scored.
 */

const val SKIP = "?"

data class Phrase(
    val input: String,
    val type: String,
    val title: String,
    val due: String?,
    val repeat: String = "NONE",
    val detail: String = "",
    val duration: Int? = null,
    val place: String? = null,
    val category: String? = null,
    val mode: String = "DRIVING",
    val trigger: String = "NONE"
)

/** What a parser answered for one line, in the table's notation. */
data class Prediction(
    val type: String,
    val title: String,
    val due: String?,
    val repeat: String,
    val detail: String,
    val duration: Int?,
    val place: String?,
    val category: String?,
    val mode: String,
    val trigger: String
)

object PhraseScorer {
    val NOW: java.time.LocalDateTime = java.time.LocalDateTime.of(2026, 12, 16, 10, 30)
    val SAVED_PLACES = listOf("Home", "Office", "North Studio")

    fun due(at: java.time.LocalDateTime?, allDay: Boolean): String? = when {
        at == null -> null
        allDay -> at.toLocalDate().toString()
        else -> "${at.toLocalDate()} %02d:%02d".format(at.hour, at.minute)
    }

    class Field(val name: String) {
        var right = 0
        var total = 0
        val misses = mutableListOf<String>()
        val rate: Double get() = if (total == 0) 1.0 else right.toDouble() / total
        fun check(input: String, expected: Any?, actual: Any?, same: Boolean = expected == actual) {
            total++
            if (same) right++ else misses += "\"$input\": expected <$expected> got <$actual>"
        }
    }

    class Report(private val fields: Map<String, Field>, val lines: Int) {
        fun rate(name: String): Double = fields.getValue(name).rate

        fun table(): String = fields.values.joinToString("\n") {
            "  %-22s %3d/%-3d %5.1f%%".format(it.name, it.right, it.total, it.rate * 100)
        }

        fun misses(): String = fields.values
            .filter { it.misses.isNotEmpty() && !it.name.endsWith("(expected)") }
            .joinToString("\n") { f -> "  [${f.name}] ${f.misses.size}\n" + f.misses.joinToString("\n") { "    $it" } }
    }

    fun score(phrases: List<Phrase>, parse: (String) -> Prediction): Report {
        val fields = listOf(
            "type", "title", "datetime", "repeat", "duration", "duration (expected)",
            "place", "place (expected)", "category", "travelMode", "placeTrigger"
        ).associateWith { Field(it) }
        fun f(name: String) = fields.getValue(name)
        for (p in phrases) {
            val got = try {
                parse(p.input)
            } catch (e: Exception) {
                Prediction("THREW", "", "THREW", "THREW", "", -1, "THREW", "THREW", "THREW", "THREW")
            }
            f("type").check(p.input, p.type, got.type)
            if (p.title != SKIP) {
                f("title").check(p.input, p.title, got.title, p.title.trim().equals(got.title.trim(), ignoreCase = true))
            }
            if (p.due != SKIP) f("datetime").check(p.input, p.due, got.due)
            f("repeat").check(p.input, "${p.repeat} ${p.detail}".trim(), "${got.repeat} ${got.detail}".trim())
            f("duration").check(p.input, p.duration, got.duration)
            if (p.duration != null) f("duration (expected)").check(p.input, p.duration, got.duration)
            if (p.place != SKIP) {
                f("place").check(p.input, p.place, got.place)
                if (p.place != null) f("place (expected)").check(p.input, p.place, got.place)
            }
            if (p.category != null) f("category").check(p.input, p.category, got.category)
            f("travelMode").check(p.input, p.mode, got.mode)
            f("placeTrigger").check(p.input, p.trigger, got.trigger)
        }
        return Report(fields, phrases.size)
    }

    /** Today's behaviour with AI off: always a reminder, with the old parser's title, date and repeat. */
    fun baseline(input: String): Prediction {
        val r = C2BaselineParser.parse(input, NOW)
        return Prediction(
            "REMINDER", r.title, due(r.dueAt, r.isAllDay), r.repeatRule, r.repeatDetail,
            null, null, null, "DRIVING", "NONE"
        )
    }

    fun classifier(input: String): Prediction {
        val q = com.example.domain.reminders.QuickAddClassifier.classify(input, NOW, SAVED_PLACES)
        return Prediction(
            q.type.name, q.title, due(q.dueAt, q.isAllDay), q.repeatRule, q.repeatDetail,
            q.durationMinutes, q.place, q.category, q.travelMode, q.placeTrigger
        )
    }
}

private fun r(
    input: String, title: String, due: String?, repeat: String = "NONE", detail: String = "",
    place: String? = null, category: String? = null, mode: String = "DRIVING", trigger: String = "NONE"
) = Phrase(input, "REMINDER", title, due, repeat, detail, null, place, category, mode, trigger)

private fun t(
    input: String, title: String, due: String? = null, duration: Int? = null,
    place: String? = null, category: String? = null, mode: String = "DRIVING"
) = Phrase(input, "TASK", title, due, "NONE", "", duration, place, category, mode)

private fun e(
    input: String, title: String, due: String?, duration: Int? = null,
    place: String? = null, category: String? = null, mode: String = "DRIVING"
) = Phrase(input, "EVENT", title, due, "NONE", "", duration, place, category, mode)

private const val TODAY = "2026-12-16"
private const val TMR = "2026-12-17"
private const val FRI = "2026-12-18"
private const val SAT = "2026-12-19"
private const val SUN = "2026-12-20"
private const val MON = "2026-12-21"
private const val TUE = "2026-12-22"

val MAIN_PHRASES: List<Phrase> = listOf(
    // Lead-ins
    r("remind me to call mum at 5 tmr", "call mum", "$TMR 17:00", category = "Relationship"),
    r("remind me to call mum tmr at 5", "call mum", "$TMR 17:00", category = "Relationship"),
    r("Remind me to water the plants tonight", "water the plants", "$TODAY 20:00", category = "Home"),
    r("remind me to take my meds at noon", "take my meds", "$TODAY 12:00", category = "Health"),
    r("reminder: submit timesheet friday", "submit timesheet", FRI),
    r("don't forget to pay the rent on friday", "pay the rent", FRI, category = "Essential"),
    r("dont forget the passport tomorrow morning", "the passport", "$TMR 09:00"),
    r("remember to feed the cat at 6pm", "feed the cat", "$TODAY 18:00"),
    r("remind me about the meeting tomorrow at 3pm", SKIP, "$TMR 15:00", category = "Work"),
    r("remind me to book a table", "book a table", null),
    r("remid me to call gran tomorow", "call gran", TMR),
    r("remind me to email the boss at 9am", "email the boss", "$TMR 09:00", category = "Work"),

    // task: / todo / event:
    t("task: sort out car insurance", "sort out car insurance"),
    t("todo buy a birthday card for dad", "buy a birthday card for dad", category = "Relationship"),
    t("task: call the landlord friday", "call the landlord", FRI),
    t("todo renew gym membership", "renew gym membership", category = "Exercise"),
    e("event: school play friday 6pm", "school play", "$FRI 18:00"),
    e("event: quiz night tmr 8pm", "quiz night", "$TMR 20:00"),

    // Plain reminders
    r("buy milk", "buy milk", null, category = "Essential"),
    r("pay rent", "pay rent", null, category = "Essential"),
    r("text Sam at 4", "text Sam", "$TODAY 16:00"),
    r("call mum 5pm", "call mum", "$TODAY 17:00", category = "Relationship"),
    r("dentist friday", "dentist", FRI, category = "Health"),
    r("pick up parcel tomorrow", "pick up parcel", TMR),
    r("send invoice mon", "send invoice", MON, category = "Work"),
    r("ring the vet at 9", "ring the vet", "$TODAY 21:00"),
    r("ring the plumber at 11", "ring the plumber", "$TODAY 11:00"),
    r("call the bank at 9am", "call the bank", "$TMR 09:00", category = "Essential"),
    r("take out bins thurday 7am", "take out bins", "$TMR 07:00", category = "Home"),
    r("return library books by saturday", "return library books", SAT),
    r("post the letter wensday at 2", "post the letter", SKIP),
    r("collect dry cleaning firday", "collect dry cleaning", FRI),
    r("check oven in 20 min", "check oven", "$TODAY 10:50"),
    r("move the car in half an hour", "move the car", "$TODAY 11:00"),
    r("switch off the iron in an hour and a half", "switch off the iron", "$TODAY 12:00"),
    r("take washing out in a couple of hours", "take washing out", "$TODAY 12:30", category = "Home"),
    r("take antibiotics in 2h", "take antibiotics", "$TODAY 12:30"),
    r("call Priya back in 45 mins", "call Priya back", "$TODAY 11:15"),
    r("chase the refund in 3 days", "chase the refund", SAT),
    r("book mot in a week", "book mot", "2026-12-23"),
    r("cancel free trial in 2 weeks", "cancel free trial", "2026-12-30"),
    r("put the chicken in the oven at half past 6", "put the chicken in the oven", "$TODAY 18:30"),
    r("leave for the station quarter to 5", "leave for the station", "$TODAY 16:45"),
    r("call dad quarter past 5 tmr", "call dad", "$TMR 17:15", category = "Relationship"),
    r("give the dog his tablet at midnight", "give the dog his tablet", "$TODAY 23:59"),
    r("lock the shed tonite", "lock the shed", "$TODAY 20:00"),
    r("message Jo 2moro", "message Jo", TMR),
    r("order flowers tommorow", "order flowers", TMR),
    r("water tomatoes tomorrrow evening", "water tomatoes", "$TMR 18:00"),
    r("ask Ben about the keys this afternoon", "ask Ben about the keys", "$TODAY 14:00"),
    r("wrap presents this weekend", "wrap presents", SAT),
    r("see the Christmas lights next weekend", "see the Christmas lights", "2026-12-26"),
    r("send the deck by end of day", "send the deck", "$TODAY 17:00"),
    r("reply to Anna eod", "reply to Anna", "$TODAY 17:00"),
    r("submit expenses end of month", "submit expenses", "2026-12-31"),
    r("renew passport jan 5", "renew passport", "2027-01-05"),
    r("tax return 31 jan", "tax return", "2027-01-31"),
    r("mum's birthday on the 22nd", "mum's birthday", TUE, category = "Relationship"),
    r("anniversary 5th of january", "anniversary", "2027-01-05", category = "Relationship"),
    r("buy crackers 12/24", "buy crackers", "2026-12-24"),
    r("pay the window cleaner next tuesday", "pay the window cleaner", TUE),
    r("phone the school next friday", "phone the school", "2026-12-25"),
    r("put recycling out sun", "put recycling out", SUN, category = "Home"),
    r("car tax on sat", "car tax", SAT),
    r("milk the day after tomorrow", "milk", FRI),
    r("call the garage nxt week", "call the garage", MON),
    r("pick up kids at 3:15", "pick up kids", "$TODAY 15:15"),
    r("charge the camera at 22:00", "charge the camera", "$TODAY 22:00"),

    // Repeats
    r("take vitamins every day at 8am", "take vitamins", "$TMR 08:00", "DAILY", category = "Health"),
    r("stretch daily", "stretch", TODAY, "DAILY"),
    r("feed the fish every morning", "feed the fish", "$TMR 09:00", "DAILY"),
    r("water plants every other day", "water plants", TODAY, "EVERY_N_DAYS", "2", category = "Home"),
    r("change the sheets every 2 weeks", "change the sheets", TODAY, "EVERY_N_DAYS", "14"),
    r("descale kettle every 30 days", "descale kettle", TODAY, "EVERY_N_DAYS", "30"),
    r("team standup every weekday 9:15", "team standup", "$TMR 09:15", "WEEKLY", "1,2,3,4,5", category = "Work"),
    r("sign the register weekdays", "sign the register", TODAY, "WEEKLY", "1,2,3,4,5"),
    r("yoga every monday 7pm", "yoga", "$MON 19:00", "WEEKLY", "1", category = "Exercise"),
    r("bins every thursday evening", "bins", "$TMR 18:00", "WEEKLY", "4", category = "Home"),
    r("piano lesson every tue and fri at 4", "piano lesson", "$FRI 16:00", "WEEKLY", "2,5"),
    r("meal prep every weekend", "meal prep", SAT, "WEEKLY", "6,7"),
    r("weekly review", "review", TODAY, "WEEKLY", category = "Work"),
    r("pay credit card monthly", "pay credit card", TODAY, "MONTHLY", category = "Essential"),
    r("rent every month on the 1st", "rent", "2027-01-01", "MONTHLY"),
    r("dentist checkup every year", "dentist checkup", TODAY, "YEARLY", category = "Health"),
    r("remind me to back up photos every week", "back up photos", TODAY, "WEEKLY"),

    // Arrive / leave
    r("take the bins out when I get home", "take the bins out", null, place = "Home", category = "Home", trigger = "ARRIVE"),
    r("when i get home call grandma", "call grandma", null, place = "Home", trigger = "ARRIVE"),
    r("buy bread when I leave work", "buy bread", null, place = "work", trigger = "LEAVE"),
    r("print the tickets when I get to the office", "print the tickets", null, place = "Office", trigger = "ARRIVE"),
    r("grab my mat when I arrive at North Studio", "grab my mat", null, place = "North Studio", trigger = "ARRIVE"),
    r("text Alex when I leave the gym", "text Alex", null, place = "gym", trigger = "LEAVE"),
    r("remind me to get petrol when I leave home", "get petrol", null, place = "Home", trigger = "LEAVE"),

    // Events: appointments and activities with a clock time
    e("meeting at North Studio 2pm", "meeting", "$TODAY 14:00", place = "North Studio", category = "Work"),
    e("Meeting with client at the office at 3pm tmr", "Meeting with client", "$TMR 15:00", place = "Office", category = "Work"),
    e("dentist appointment tomorrow at 3", "dentist appointment", "$TMR 15:00", category = "Health"),
    e("doctor friday 9:40", "doctor", "$FRI 09:40", category = "Health"),
    e("lunch with Priya friday 12:30", "lunch with Priya", "$FRI 12:30"),
    e("lunch at Dishoom 1pm", "lunch", "$TODAY 13:00", place = "Dishoom"),
    e("dinner with mum sat 7pm", "dinner with mum", "$SAT 19:00", category = "Relationship"),
    e("interview mon at 10", "interview", "$MON 10:00"),
    e("flight to Rome sat 6:25am", "flight to Rome", "$SAT 06:25"),
    e("Jess party saturday at 8", "Jess party", "$SAT 08:00"),
    e("call with Marco at 4pm", "call with Marco", "$TODAY 16:00"),
    e("sync with design team tmr 11am", "sync with design team", "$TMR 11:00"),
    e("standup 9:15", "standup", "$TMR 09:15", category = "Work"),
    e("gym at 6pm", "gym", "$TODAY 18:00", category = "Exercise"),
    e("yoga @ North Studio 7pm", "yoga", "$TODAY 19:00", place = "North Studio", category = "Exercise"),
    e("run 7am tomorrow", "run", "$TMR 07:00", category = "Exercise"),
    e("study at the library at 4", "study", "$TODAY 16:00", place = "library", category = "Deep Work"),
    e("write thesis chapter tomorrow 9am", "write thesis chapter", "$TMR 09:00", category = "Deep Work"),
    e("clean the flat saturday at 11", "clean the flat", "$SAT 11:00", category = "Home"),
    e("swimming lesson sunday 10am", "swimming lesson", "$SUN 10:00"),
    e("coffee meeting @Blue Bottle 3pm", "coffee meeting", "$TODAY 15:00", place = "Blue Bottle", category = "Work"),
    e("doctor at noon", "doctor", "$TODAY 12:00", category = "Health"),

    // Events: ranges and durations with a clock time
    e("football 5-6pm", "football", "$TODAY 17:00", 60, category = "Exercise"),
    e("workshop 5pm-6pm friday", "workshop", "$FRI 17:00", 60),
    e("budget meeting tomorrow 9:30-11", "budget meeting", "$TMR 09:30", 90, category = "Work"),
    e("office hours from 2 to 3", "office hours", "$TODAY 14:00", 60),
    e("pairing between 2 and 4 tmr", "pairing", "$TMR 14:00", 120),
    e("brunch 11-1 sunday", "brunch", "$SUN 11:00", 120),
    e("planning 10-11 mon", "planning", "$MON 10:00", 60),
    e("deep work 9am for 2h tomorrow", "deep work", "$TMR 09:00", 120, category = "Deep Work"),
    e("gym 6pm 45 min", "gym", "$TODAY 18:00", 45, category = "Exercise"),
    e("meditate at 9pm for 15 mins", "meditate", "$TODAY 21:00", 15, category = "Health"),
    e("client call 2pm for 30 min", "client call", "$TODAY 14:00", 30, category = "Work"),
    e("therapy tue 5pm 1h", "therapy", "$TUE 17:00", 60, category = "Health"),
    e("revision session tonight at 8 for 1.5 hours", "revision session", "$TODAY 20:00", 90),

    // Tasks: effort word or duration, no clock time
    t("write project proposal", "write project proposal", category = "Deep Work"),
    t("draft blog post tomorrow", "draft blog post", TMR, category = "Deep Work"),
    t("finish the report by friday", "finish the report", FRI, category = "Work"),
    t("prepare presentation for mon", "prepare presentation", MON, category = "Work"),
    t("study biology 2h", "study biology", duration = 120, category = "Deep Work"),
    t("review pull requests 45 mins", "review pull requests", duration = 45, category = "Work"),
    t("deep work 2h", "deep work", duration = 120, category = "Deep Work"),
    t("gym 45 min", "gym", duration = 45, category = "Exercise"),
    t("workout tomorrow morning", "workout", TMR, category = "Exercise"),
    t("clean the bathroom this weekend", "clean the bathroom", SAT, category = "Home"),
    t("tidy the garage", "tidy the garage", category = "Home"),
    t("plan the holiday tonight", "plan the holiday", TODAY),
    t("read chapter 4 for 30 minutes", "read chapter 4", duration = 30),
    t("fix the leaking tap", "fix the leaking tap"),
    t("code the login screen 1h30", "code the login screen", duration = 90, category = "Deep Work"),
    t("research laptops", "research laptops", category = "Deep Work"),
    t("design the poster in the afternoon", "design the poster", category = "Deep Work"),
    t("build the bookshelf sunday", "build the bookshelf", SUN),
    t("practise guitar for half an hour", "practise guitar", duration = 30),
    t("sort photos for 1.5 hours", "sort photos", duration = 90),
    t("call insurance for 20 min", "call insurance", duration = 20),
    t("study for exam for 3 hours tmr", "study for exam", TMR, 180, category = "Deep Work"),
    t("urgent finish the grant application", "finish the grant application"),
    t("finish slides !! friday", "finish slides", FRI),
    t("write cover letter asap", "write cover letter", category = "Deep Work"),
    r("call the bank asap", "call the bank asap", null, category = "Essential"),

    // Travel modes
    e("meeting at North Studio 2pm by bus", "meeting", "$TODAY 14:00", place = "North Studio", category = "Work", mode = "TRANSIT"),
    e("dentist 4pm by train", "dentist", "$TODAY 16:00", category = "Health", mode = "TRANSIT"),
    e("cycle to yoga 7pm", SKIP, "$TODAY 19:00", category = "Exercise", mode = "CYCLING"),
    e("walking to dinner with Sam 8pm", SKIP, "$TODAY 20:00", category = "Relationship", mode = "WALKING"),
    r("walk to school tomorrow", SKIP, TMR, place = SKIP, mode = "WALKING"),
    r("walk the dog at 5", "walk the dog", "$TODAY 17:00"),

    // Lowercase, saved-place spelling, no punctuation
    e("meeting at north studio tmr 2pm", "meeting", "$TMR 14:00", place = "North Studio", category = "Work"),
    e("yoga at home 8am tmr", "yoga", "$TMR 08:00", place = "Home", category = "Exercise"),
    e("standup at work 9am mon", "standup", "$MON 09:00", place = "work", category = "Work"),
    e("gym class at the gym friday 6pm", "gym class", "$FRI 18:00", place = "gym", category = "Exercise"),

    // Negatives: nothing here is a date, time, duration or place
    r("Buy 2 litres of milk", "Buy 2 litres of milk", null),
    r("Call 911", "Call 911", null),
    t("Look at the report", "Look at the report"),
    r("Score was 3 to 2", "Score was 3 to 2", null),
    r("May need to call the bank", "May need to call the bank", null),
    r("Good at chess", "Good at chess", null),
    r("Sat in the sun with Mon", "Sat in the sun with Mon", null),
    r("Order 2 x 4 timber", "Order 2 x 4 timber", null),
    r("Watch 12 Angry Men", "Watch 12 Angry Men", null),
    r("Book table for 2", "Book table for 2", null),
    r("Pay Jess the 45 quid", "Pay Jess the 45 quid", null),
    r("Email Jan about the sofa", "Email Jan about the sofa", null),
    r("Call April about the flat", "Call April about the flat", null),
    r("Ask about the 2nd quote", "Ask about the 2nd quote", null),
    r("Buy size 10 shoes", "Buy size 10 shoes", null),
    r("Get AA batteries", "Get AA batteries", null),
    r("Print page 3 of the form", "Print page 3 of the form", null),
    r("Text 07700 900123", "Text 07700 900123", null),
    r("Check the sun cream", "Check the sun cream", null),
    r("Meet the new neighbours at some point", "Meet the new neighbours at some point", null),
    r("Laugh at the joke book", "Laugh at the joke book", null),
    r("Ask how mum is", "Ask how mum is", null, category = "Relationship"),
    r("Buy stamps for 5 cards", "Buy stamps for 5 cards", null),
    r("Order the 24 pack", "Order the 24 pack", null),
    r("Renew form B12", "Renew form B12", null),
    r("Find the second sock", "Find the second sock", null),
    r("Look into 0% balance cards", "Look into 0% balance cards", null),
    r("Return the dress to Next", "Return the dress to Next", null),
    r("Ask Wed about the van", "Ask Wed about the van", null),
    t("Read 1984", "Read 1984"),
    t("Read chapter 12", "Read chapter 12"),
    t("Read Chapter 5-6", "Read Chapter 5-6"),
    t("Fix bug 4312", "Fix bug 4312"),
    t("Plan 3 meals", "Plan 3 meals")
)
