package com.example

import com.example.domain.PromptQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptQueueTest {
    private val launched = mutableListOf<String>()
    private fun queue() = PromptQueue<String> { launched += it }

    @Test fun `answered before resume launches the next once, after resume`() {
        val q = queue()
        q.onResume()
        q.ask("A"); q.ask("B"); q.ask("C")
        assertEquals(listOf("A"), launched)
        q.onPause()                 // dialog A is up
        q.answered("A")             // answer arrives before onResume
        assertEquals(listOf("A"), launched)
        q.onResume()
        assertEquals(listOf("A", "B"), launched)
        assertEquals("B", q.showing)
        q.onPause(); q.answered("B"); q.onResume()
        assertEquals(listOf("A", "B", "C"), launched)
        q.onPause(); q.answered("C"); q.onResume()
        assertEquals(listOf("A", "B", "C"), launched)
        assertNull(q.showing)
    }

    @Test fun `after re-creation the queue resumes in order`() {
        val old = queue()
        old.onResume(); old.ask("A"); old.ask("B"); old.ask("C"); old.onPause()
        val saved = old.showing to old.queued
        val q = queue()
        q.restore(saved.first, saved.second)
        q.answered("A")             // redelivered at onStart
        q.onResume()
        assertEquals(listOf("A", "B"), launched)
        assertEquals(listOf("C"), q.queued)
    }

    @Test fun `a prompt that never answers doesn't block later ones`() {
        val q = queue()
        q.onResume(); q.ask("A"); q.ask("B"); q.onPause()
        q.onResume()                // A's answer was lost
        assertEquals(listOf("A", "B"), launched)
        q.answered("A")             // a late answer for A doesn't touch B
        assertEquals("B", q.showing)
    }

    @Test fun `an answer given at once moves straight on`() {
        lateinit var q: PromptQueue<String>
        q = PromptQueue { launched += it; if (it == "A") q.answered("A") }   // already granted
        q.onResume()
        q.ask("A"); q.ask("B")
        assertEquals(listOf("A", "B"), launched)
        assertEquals("B", q.showing)
    }

    @Test fun `asking while paused waits for resume`() {
        val q = queue()
        q.ask("A")
        assertEquals(emptyList<String>(), launched)
        q.onResume()
        assertEquals(listOf("A"), launched)
    }
}
