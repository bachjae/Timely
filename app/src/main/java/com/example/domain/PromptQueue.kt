package com.example.domain

/**
 * Runs permission prompts one at a time. Android shows one permission dialog at a time and drops
 * a second request made while one is up.
 *
 * Answers normally arrive just before the activity resumes (after re-creation, as it starts). So
 * the next prompt is only launched while resumed, and a prompt still open when the activity
 * resumes never answered: it is dropped rather than block every later prompt.
 */
class PromptQueue<T : Any>(private val launch: (T) -> Unit) {
    var showing: T? = null
        private set
    private val waiting = ArrayDeque<T>()
    private var resumed = false

    val queued: List<T> get() = waiting.toList()

    fun ask(prompt: T) {
        if (showing != null || !resumed) {
            if (prompt != showing && prompt !in waiting) waiting.addLast(prompt)
            return
        }
        showing = prompt
        if (runCatching { launch(prompt) }.isFailure) answered(prompt)
    }

    fun answered(prompt: T) {
        if (showing != prompt) return
        showing = null
        if (resumed) next()
    }

    fun onResume() {
        resumed = true
        showing = null
        next()
    }

    fun onPause() {
        resumed = false
    }

    fun restore(showing: T?, queued: List<T>) {
        this.showing = showing
        waiting.clear()
        waiting.addAll(queued)
    }

    private fun next() {
        if (showing == null) waiting.removeFirstOrNull()?.let(::ask)
    }
}
