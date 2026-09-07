import Foundation
import UserNotifications
import TimelyShared

/// Local reminders, and the two things you can do about one without opening the app.
///
/// The timing rules are not here — they are `ScheduleReminderPlanner` in the shared module, the
/// same code Android's worker runs. What is here is only the platform half: asking permission,
/// registering the actions, and handing iOS a set of scheduled notifications.
///
/// The one structural difference from Android is unavoidable. Android wakes a worker on a cadence
/// and decides what is due each time; iOS does not let an app do that, so reminders are scheduled
/// ahead of time and rescheduled whenever the plan changes. The shared planner still decides
/// *what* deserves a reminder, so the two platforms are never reminding about different things.
@MainActor
final class Notifications: NSObject, UNUserNotificationCenterDelegate {

    static let shared = Notifications()

    private let centre = UNUserNotificationCenter.current()

    /// Set by the app so an action tapped in the shade reaches the same code a tap in the app does.
    var onComplete: ((Int64) async -> Void)?
    var onSnooze: ((Int64) async -> Void)?

    private enum Category {
        static let block = "TIMELY_BLOCK"
    }

    private enum Action {
        static let done = "TIMELY_DONE"
        static let snooze = "TIMELY_SNOOZE"
    }

    func configure() {
        centre.delegate = self
        centre.setNotificationCategories([
            UNNotificationCategory(
                identifier: Category.block,
                actions: [
                    UNNotificationAction(identifier: Action.done, title: "Done", options: []),
                    UNNotificationAction(
                        identifier: Action.snooze,
                        title: "Snooze \(15)m",
                        options: []
                    )
                ],
                intentIdentifiers: [],
                options: []
            )
        ])
    }

    func requestPermission() async -> Bool {
        (try? await centre.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
    }

    /// Rewrites every pending reminder from the current plan.
    ///
    /// Cancel-then-schedule rather than diffing: the set is small, the cost is nothing, and a diff
    /// that gets it wrong leaves a reminder for a block that has moved — which is worse than no
    /// reminder, because it teaches people to ignore them.
    func reschedule(tasks: [TaskBlockEntity], settings: AppSettingsEntity, companionName: String) async {
        centre.removeAllPendingNotificationRequests()
        guard settings.notificationsEnabled, settings.taskRemindersEnabled else { return }

        let today = CalendarDate.shared.today()
        let upcoming = tasks.filter {
            !$0.isBacklog && !$0.isCompleted && $0.dateString >= today
        }

        for task in upcoming {
            // "Starting soon", at the user's own lead time.
            await schedule(
                task: task,
                variant: 0,
                fireMinutes: task.startTimeMinutes - settings.reminderLeadMinutes,
                title: "Starting soon",
                body: "\"\(task.title)\" starts in \(settings.reminderLeadMinutes) min."
            )

            // "Leave now", only when a journey has actually been measured. Inventing one would be
            // the same lie the Android buffer inserter refuses to tell.
            if task.travelTimeMinutes > 0 {
                let departure = task.startTimeMinutes - task.travelTimeMinutes
                await schedule(
                    task: task,
                    variant: 1,
                    fireMinutes: departure - task.leaveAlertMinutes,
                    title: "Time to head out",
                    body: "Leave now for \"\(task.title)\" — about \(task.travelTimeMinutes) min of travel"
                        + (task.location.isEmpty ? "." : " to \(task.location).")
                )
            }
        }
    }

    private func schedule(
        task: TaskBlockEntity,
        variant: Int,
        fireMinutes: Int32,
        title: String,
        body: String
    ) async {
        guard fireMinutes > 0,
              let day = CalendarDate.shared.parse(dateString: task.dateString) else { return }

        var components = DateComponents()
        components.year = Int(day.year)
        components.month = Int(day.monthNumber)
        components.day = Int(day.dayOfMonth)
        components.hour = Int(fireMinutes / 60)
        components.minute = Int(fireMinutes % 60)

        guard let fireDate = Calendar.current.date(from: components), fireDate > Date() else { return }

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.categoryIdentifier = Category.block
        content.userInfo = ["taskId": task.id]

        // Variant in the identifier so "leave now" and "starts soon" cannot replace each other —
        // the exact bug Android's notification ids had, where on a block with travel the one
        // telling you to go was the one that got overwritten.
        let request = UNNotificationRequest(
            identifier: "block-\(task.id)-\(variant)",
            content: content,
            trigger: UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
        )
        try? await centre.add(request)
    }

    // MARK: - Acting from the shade

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let taskId = response.notification.request.content.userInfo["taskId"] as? Int64
        Task { @MainActor in
            defer { completionHandler() }
            guard let taskId else { return }
            switch response.actionIdentifier {
            case Action.done: await self.onComplete?(taskId)
            case Action.snooze: await self.onSnooze?(taskId)
            default: break
            }
        }
    }

    /// Shows a reminder even with the app open, so a block starting while you are looking at a
    /// different screen still says so.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .sound])
    }
}
