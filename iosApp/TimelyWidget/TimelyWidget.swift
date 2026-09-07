import WidgetKit
import SwiftUI
import AppIntents
import TimelyShared

/// Timmy on the home screen: his face, a line about the day, and the next thing due.
///
/// The counterpart to the Android widget, and it makes the same two choices. It reads the same
/// database the app does — through an app group, since a widget runs in its own process — and it
/// derives the mood through the same shared engine, so the face on the home screen is never
/// telling a different story from the one inside the app.
///
/// The tick is an AppIntent rather than a deep link. Opening the app to mark something done is the
/// round trip where the habit dies, which is the whole reason the Android widget grew one.
struct TimelyWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "TimelyWidget", provider: TimelyProvider()) { entry in
            TimelyWidgetView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("Timely")
        .description("How today is going, and what's next.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct TimelyEntry: TimelyEntryProtocol, TimelineEntry {
    let date: Date
    let companionName: String
    let mood: HamsterMood
    let line: String
    let detail: String
    let nextTaskId: Int64?
}

protocol TimelyEntryProtocol {}

struct TimelyProvider: TimelineProvider {

    func placeholder(in context: Context) -> TimelyEntry {
        TimelyEntry(
            date: Date(),
            companionName: "Timmy",
            mood: .flowHappy,
            line: "Ready when you are.",
            detail: "Nothing planned yet",
            nextTaskId: nil
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (TimelyEntry) -> Void) {
        completion(read())
    }

    /// Refreshed every fifteen minutes, and immediately whenever the app changes the schedule.
    ///
    /// The app's own reload is what matters: waiting for the system's cadence means ticking a
    /// block off leaves the widget visibly stale, which was exactly the complaint on Android.
    func getTimeline(in context: Context, completion: @escaping (Timeline<TimelyEntry>) -> Void) {
        let entry = read()
        let next = Calendar.current.date(byAdding: .minute, value: 15, to: Date()) ?? Date()
        completion(Timeline(entries: [entry], policy: .after(next)))
    }

    private func read() -> TimelyEntry {
        let store = WidgetStore.shared
        let today = CalendarDate.shared.today()
        let nowMinutes = CalendarDate.shared.nowMinutesOfDay()

        let todayTasks = store.tasks(on: today).filter { !$0.isBacklog }
        let profile = store.profile() ?? MascotProfileEntity(id: 0)

        let mood = GamificationEngine.shared.evaluateMood(
            todayTasks: todayTasks,
            profile: profile,
            nowMinutesOfDay: nowMinutes,
            nowMillis: CalendarDate.shared.nowMillis()
        )
        let context = GamificationEngine.shared.buildMoodContext(
            todayTasks: todayTasks,
            nowMinutesOfDay: nowMinutes
        )
        let progress = GamificationEngine.shared.computeDayProgress(
            todayTasks: todayTasks,
            nowMinutesOfDay: nowMinutes
        )

        // Whatever is running now, else the soonest still to come. Not simply the earliest
        // unfinished block: at half past two that would be the nine o'clock one you already
        // missed, and offering to tick that is never what the tap meant.
        let inProgress = todayTasks.first {
            !$0.isCompleted && $0.startTimeMinutes <= nowMinutes
                && nowMinutes < $0.startTimeMinutes + $0.durationMinutes
        }
        let upcoming = todayTasks
            .filter { !$0.isCompleted && $0.startTimeMinutes >= nowMinutes }
            .min { $0.startTimeMinutes < $1.startTimeMinutes }
        let next = inProgress ?? upcoming

        return TimelyEntry(
            date: Date(),
            companionName: profile.name,
            mood: mood,
            line: mood.dialogueFor(context: context, companionName: profile.name),
            detail: next.map { "Next: \($0.title) at \(CalendarDate.shared.formatClock(minutesOfDay: $0.startTimeMinutes))" }
                ?? progress.headline,
            nextTaskId: next?.id
        )
    }
}

struct TimelyWidgetView: View {
    let entry: TimelyEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        HStack(spacing: 12) {
            Image("TimmyNeutral")
                .resizable()
                .scaledToFit()
                .frame(width: family == .systemSmall ? 44 : 52)

            VStack(alignment: .leading, spacing: 3) {
                Text(entry.line)
                    .font(.caption.bold())
                    .lineLimit(2)
                Text(entry.detail)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }

            Spacer(minLength: 0)

            // Hidden when there is nothing to tick: a button that does nothing is worse than no
            // button.
            if let nextTaskId = entry.nextTaskId, family != .systemSmall {
                Button(intent: CompleteNextBlockIntent(taskId: String(nextTaskId))) {
                    Image(systemName: "checkmark")
                        .font(.headline)
                }
                .buttonStyle(.plain)
                .tint(.accentColor)
            }
        }
        .padding(4)
    }
}

/// Ticking off whatever is running now, or next, without opening the app.
///
/// The id is carried but re-checked: the system may have drawn this widget an hour before a thumb
/// arrived, and the block that was next then may be done, moved or deleted now.
struct CompleteNextBlockIntent: AppIntent {
    static var title: LocalizedStringResource = "Mark the next block done"

    @Parameter(title: "Task")
    var taskId: String

    init() {}
    init(taskId: String) { self.taskId = taskId }

    func perform() async throws -> some IntentResult {
        guard let id = Int64(taskId) else { return .result() }
        WidgetStore.shared.completeIfStillOpen(id: id)
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}
