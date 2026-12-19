package com.example.domain

import com.example.data.local.TaskBlockEntity

/**
 * Presentation-only privacy masking. The stored row keeps its real title -- only what is drawn on
 * screen changes -- so turning the setting off restores the original text, and nothing that writes
 * a task back to the database can accidentally persist the mask.
 */
fun TaskBlockEntity.displayTitle(maskImported: Boolean): String =
    if (maskImported && calendarSubscriptionId != 0L) "Busy" else title

fun TaskBlockEntity.displayLocation(maskImported: Boolean): String =
    if (maskImported && calendarSubscriptionId != 0L) "" else location

/** Title of the block "Head home after" adds; also how one is recognised. */
const val RETURN_TITLE = "Back home"

/** True for the trip-home block that belongs to the block with [eventId]. */
fun TaskBlockEntity.isReturnLegOf(eventId: Long): Boolean =
    eventId != 0L && parentTaskId == eventId && !isSplitSubtask && title == RETURN_TITLE
