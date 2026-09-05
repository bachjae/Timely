package com.example.ui.schedule

/**
 * Turns a vertical drag into a new start time.
 *
 * Moving a block used to mean opening it, tapping into the time row, working the wheel and saving
 * — four steps to shift something by fifteen minutes. Dragging is the obvious gesture, and the
 * arithmetic behind it is worth keeping out of the composable so it can be tested without a
 * screen.
 *
 * The grid's rows are not a fixed height (an hour with three blocks in it is taller than an empty
 * one), so distance is deliberately *not* mapped by hit-testing which row the finger is over.
 * Instead a fixed number of pixels means an hour, always. That trades pixel-perfect correspondence
 * with the grid for something more valuable: the same finger movement means the same amount of
 * time everywhere on the screen, whatever the day looks like.
 */
object DragReschedule {

    /** Blocks land on quarter hours. Finer than this is fiddly on a phone and rarely meant. */
    const val SNAP_MINUTES = 15

    /** Screen distance that stands for one hour of dragging. */
    const val DP_PER_HOUR = 64f

    private const val MINUTES_PER_DAY = 1440

    /**
     * The start time a block should take, given how far it has been dragged.
     *
     * @param originalStartMinutes where the block was before the drag began.
     * @param dragPx how far the finger has moved vertically, in pixels. Down is positive, which
     *   is later — matching the direction the day runs on screen.
     * @param pxPerHour pixels standing for one hour, from [DP_PER_HOUR] converted at the current
     *   display density.
     * @param durationMinutes the block's length, so it cannot be dragged off the end of the day.
     *
     * Clamped inside the day: a block dragged past midnight has nowhere to be drawn, and one
     * dragged above 00:00 would take a negative start time straight into the scheduler.
     */
    fun startForDrag(
        originalStartMinutes: Int,
        dragPx: Float,
        pxPerHour: Float,
        durationMinutes: Int
    ): Int {
        if (pxPerHour <= 0f) return originalStartMinutes

        val draggedMinutes = (dragPx / pxPerHour) * 60f
        val raw = originalStartMinutes + draggedMinutes
        val snapped = (Math.round(raw / SNAP_MINUTES) * SNAP_MINUTES)

        val latestStart = MINUTES_PER_DAY - durationMinutes.coerceIn(1, MINUTES_PER_DAY)
        return snapped.coerceIn(0, latestStart.coerceAtLeast(0))
    }

    /** True when the drag has actually moved the block somewhere new. */
    fun isRealMove(originalStartMinutes: Int, newStartMinutes: Int): Boolean =
        originalStartMinutes != newStartMinutes
}
