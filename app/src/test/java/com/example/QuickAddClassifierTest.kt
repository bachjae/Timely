package com.example

import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAddClassifierTest {
    @Test
    fun mainPhraseAccuracy() {
        val before = PhraseScorer.score(MAIN_PHRASES, PhraseScorer::baseline)
        val after = PhraseScorer.score(MAIN_PHRASES, PhraseScorer::classifier)
        println("MAIN set: ${MAIN_PHRASES.size} lines\nBEFORE\n${before.table()}\nAFTER\n${after.table()}")
        println("MAIN misses after\n${after.misses()}")
        assertTrue("need 170 lines, have ${MAIN_PHRASES.size}", MAIN_PHRASES.size >= 170)
        assertTrue("type accuracy ${after.rate("type")}\n${after.misses()}", after.rate("type") >= 0.90)
        assertTrue("date/time accuracy ${after.rate("datetime")}\n${after.misses()}", after.rate("datetime") >= 0.90)
    }
}
