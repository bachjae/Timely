package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.delay

object CalendarSyncManager {

    data class SyncStatus(
        val isGoogleCalendarConnected: Boolean = true,
        val isOutlookConnected: Boolean = false,
        val isAppleCalendarConnected: Boolean = false,
        val isPrivacyMaskingEnabled: Boolean = true, // Masks personal event titles as "Busy" on work calendar
        val lastSyncTimestamp: Long = System.currentTimeMillis(),
        val isSyncing: Boolean = false
    )

    data class ImportedInboxTask(
        val externalId: String,
        val source: String, // "Todoist", "Linear", "Asana", "Notion", "Jira"
        val title: String,
        val estimatedMinutes: Int,
        val energyLevel: String,
        val priority: String
    )

    fun getSampleExternalInboxTasks(): List<ImportedInboxTask> {
        return listOf(
            ImportedInboxTask(
                externalId = "LIN-402",
                source = "Linear",
                title = "Refactor database migration pipeline",
                estimatedMinutes = 90,
                energyLevel = "HIGH_DEEP",
                priority = "P1"
            ),
            ImportedInboxTask(
                externalId = "TOD-118",
                source = "Todoist",
                title = "Review Q3 team roadmap & feedback",
                estimatedMinutes = 45,
                energyLevel = "MEDIUM_COLLAB",
                priority = "P2"
            ),
            ImportedInboxTask(
                externalId = "NOT-881",
                source = "Notion",
                title = "Draft UX design specification for mobile sync",
                estimatedMinutes = 60,
                energyLevel = "HIGH_DEEP",
                priority = "P1"
            ),
            ImportedInboxTask(
                externalId = "JIR-993",
                source = "Jira",
                title = "Security audit log review & export tests",
                estimatedMinutes = 45,
                energyLevel = "LOW_SHALLOW",
                priority = "P3"
            )
        )
    }

    /**
     * Converts an imported external task to a TaskBlockEntity
     */
    fun convertInboxTaskToEntity(
        inboxTask: ImportedInboxTask,
        dateString: String
    ): TaskBlockEntity {
        return TaskBlockEntity(
            title = "[${inboxTask.source}] ${inboxTask.title}",
            description = "Imported ticket #${inboxTask.externalId} • Priority ${inboxTask.priority}",
            category = when (inboxTask.source) {
                "Linear", "Jira" -> "Work"
                "Notion" -> "Deep Work"
                else -> "Essential"
            },
            dateString = dateString,
            startTimeMinutes = 0,
            durationMinutes = inboxTask.estimatedMinutes,
            energyLevel = inboxTask.energyLevel,
            calendarSource = inboxTask.source.uppercase(),
            isBacklog = true
        )
    }

    /**
     * Privacy Masking: Transforms event titles to generic "Busy / Focused" when shared to public/work calendars
     */
    fun applyPrivacyMask(task: TaskBlockEntity, isWorkCalendar: Boolean): String {
        if (!isWorkCalendar) return task.title
        return if (task.category in listOf("Health", "Exercise", "Relationship", "Home")) {
            "Busy (Protected Personal Block)"
        } else {
            task.title
        }
    }
}
