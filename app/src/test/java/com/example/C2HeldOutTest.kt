package com.example

import org.junit.Assert.assertTrue
import org.junit.Test

/** Prints accuracy on lines the rule writer never saw. Deliberately asserts no score. */
class C2HeldOutTest {
    @Test
    fun heldOutAccuracy() {
        val before = PhraseScorer.score(HELD_OUT_PHRASES, PhraseScorer::baseline)
        val after = PhraseScorer.score(HELD_OUT_PHRASES, PhraseScorer::classifier)
        println("HELD-OUT set: ${HELD_OUT_PHRASES.size} lines\nBEFORE\n${before.table()}\nAFTER\n${after.table()}")
        println("HELD-OUT misses after\n${after.misses()}")
        assertTrue(HELD_OUT_PHRASES.size >= 40)
    }
}
