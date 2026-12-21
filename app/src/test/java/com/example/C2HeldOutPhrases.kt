package com.example

/* Held-out lines. Whoever writes the quick-add rules must not read this file. */

private const val D16 = "2026-12-16"
private const val D17 = "2026-12-17"
private const val D18 = "2026-12-18"
private const val D19 = "2026-12-19"
private const val D20 = "2026-12-20"
private const val D21 = "2026-12-21"
private const val D22 = "2026-12-22"

private fun p(
    input: String, type: String, title: String, due: String? = null, repeat: String = "NONE", detail: String = "",
    duration: Int? = null, place: String? = null, category: String? = null, mode: String = "DRIVING",
    trigger: String = "NONE"
) = Phrase(input, type, title, due, repeat, detail, duration, place, category, mode, trigger)

val HELD_OUT_PHRASES: List<Phrase> = listOf(
    p("gotta ring grandad tmrw at 7pm", "REMINDER", "gotta ring grandad", "$D17 19:00"),
    p("Can you remind me to defrost the turkey on sunday", "REMINDER", SKIP, D20),
    p("pls remind me 2 pay the gas bill friday", "REMINDER", SKIP, D18, category = "Essential"),
    p("remember to take the laptop charger in the morning", "REMINDER", "take the laptop charger", "$D17 09:00"),
    p("optician 11:45 on monday", "REMINDER", "optician", "$D21 11:45"),
    p("chase Oli sat 10.30", "REMINDER", "chase Oli", "$D19 10:30"),
    p("vet appointment for Biscuit thurs 4:20pm", "EVENT", "vet appointment for Biscuit", "$D17 16:20"),
    p("parents evening class tue 6 to 7:30pm", "EVENT", "parents evening class", "$D22 18:00", duration = 90),
    p("1:1 with Hannah 3pm half an hour", "EVENT", "1:1 with Hannah", "$D16 15:00", duration = 30),
    p("quarterly review meeting friday from 10 till 12", "EVENT", "quarterly review meeting", "$D18 10:00", duration = 120, category = "Work"),
    p("book a table for mum and dads anniversary", "REMINDER", "book a table for mum and dads anniversary", category = "Relationship"),
    p("ping Theo 7:15am thursday", "REMINDER", "ping Theo", "$D17 07:15"),
    p("5k run sunday 8am", "EVENT", "5k run", "$D20 08:00", category = "Exercise"),
    p("pilates class at Core Lab 6:30pm", "EVENT", "pilates class", "$D16 18:30", place = "Core Lab"),
    p("boss wants a meeting at 1", "EVENT", "boss wants a meeting", "$D16 13:00", category = "Work"),
    p("lunch @ Pret 12:15 tomorrow", "EVENT", "lunch", "$D17 12:15", place = "Pret"),
    p("doctors appt monday morning at 8", "EVENT", "doctors appt", "$D21 08:00", category = "Health"),
    p("dinner with Aisha at Nopi saturday 8pm", "EVENT", "dinner with Aisha", "$D19 20:00", place = "Nopi", category = "Relationship"),
    p("standup in the office at 9:45 tomorrow", "EVENT", "standup in the office", "$D17 09:45", category = "Work"),
    p("dentist friday 2pm, going by bus", "EVENT", SKIP, "$D18 14:00", category = "Health", mode = "TRANSIT"),
    p("flight home dec 23 at 17:40", "EVENT", "flight home", "2026-12-23 17:40"),
    p("write up lab results 90 minutes", "TASK", "write up lab results", duration = 90, category = "Deep Work"),
    p("hoover and mop for an hour", "TASK", "hoover and mop", duration = 60),
    p("revise chemistry for two hours tonight", "TASK", "revise chemistry", D16, duration = 120),
    p("prep slides for the client by thursday", "TASK", SKIP, D17, category = "Work"),
    p("an hour of deep work tomorrow", "TASK", SKIP, D17, duration = 60, category = "Deep Work"),
    p("laundry 40min", "TASK", "laundry", duration = 40, category = "Home"),
    p("go for a run saturday morning", "TASK", "go for a run", D19, category = "Exercise"),
    p("finish chapter three draft before friday", "TASK", SKIP, D18, category = "Deep Work"),
    p("cook batch of chilli sunday", "REMINDER", "cook batch of chilli", D20, category = "Home"),
    p("update my cv", "REMINDER", "update my cv"),
    p("important: design review doc", "TASK", SKIP, category = "Deep Work"),
    p("water the bonsai every 3 days", "REMINDER", "water the bonsai", D16, "EVERY_N_DAYS", "3"),
    p("flea treatment for Biscuit every month", "REMINDER", "flea treatment for Biscuit", D16, "MONTHLY"),
    p("choir every wednesday at 7:30pm", "REMINDER", "choir", "$D16 19:30", "WEEKLY", "3"),
    p("floss every night", "REMINDER", "floss", SKIP, "DAILY"),
    p("check smoke alarm every sunday morning", "REMINDER", "check smoke alarm", "$D20 09:00", "WEEKLY", "7"),
    p("log hours every mon, wed and fri at 5pm", "REMINDER", "log hours", "$D16 17:00", "WEEKLY", "1,3,5"),
    p("Grans birthday every year on 3 march", "REMINDER", "Grans birthday", "2027-03-03", "YEARLY", category = "Relationship"),
    p("shred old statements when i get back home", "REMINDER", "shred old statements", place = "Home", trigger = "ARRIVE"),
    p("ask reception about parking when I get to North Studio", "REMINDER", "ask reception about parking", place = "North Studio", trigger = "ARRIVE"),
    p("when I leave the office ring the takeaway", "REMINDER", "ring the takeaway", place = "Office", trigger = "LEAVE"),
    p("return the drill when I arrive at Dave's", "REMINDER", "return the drill", place = "Dave's", trigger = "ARRIVE"),
    p("boiler man coming between 8 and 1 on friday", "EVENT", "boiler man coming", "$D18 08:00", duration = 300),
    p("top up the meter in ten minutes", "REMINDER", "top up the meter", "$D16 10:40"),
    p("get the cake out in 25", "REMINDER", SKIP, SKIP),
    p("renew car insurance on the 28th", "REMINDER", "renew car insurance", "2026-12-28"),
    p("hand in forms 8 jan", "REMINDER", "hand in forms", "2027-01-08"),
    p("sort out secret santa next monday", "REMINDER", "sort out secret santa", D21),
    p("Buy 6 eggs and 2 pints", "REMINDER", "Buy 6 eggs and 2 pints"),
    p("Tell Sunny the gate code is 4455", "TASK", "Tell Sunny the gate code is 4455"),
    p("Watch the second half of 24", "REMINDER", "Watch the second half of 24"),
    p("Find out who won 3-1", "REMINDER", "Find out who won 3-1"),
    p("Get a present for May", "REMINDER", "Get a present for May"),
    p("Look at flights under 200", "REMINDER", "Look at flights under 200"),
    p("Ask if Marty is at risk", "REMINDER", "Ask if Marty is at risk"),
    p("Read Room 101", "TASK", "Read Room 101"),
    p("Order number 12 from the menu", "REMINDER", "Order number 12 from the menu")
)
