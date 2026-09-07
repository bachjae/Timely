import SwiftUI
import TimelyShared

/// The morning kick-off: look at the day before it starts, and say what it is for.
struct MorningKickoffView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss
    @State private var intention = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("\(model.tasksOnSelectedDate.count) blocks, \(plannedHours) planned.")
                        .font(.headline)
                } header: {
                    Text("Today")
                }

                Section("What is today actually for?") {
                    TextField("One line", text: $intention, axis: .vertical)
                        .lineLimit(2...4)
                }

                Section {
                    ForEach(model.tasksOnSelectedDate, id: \.id) { task in
                        HStack {
                            Text(CalendarDate.shared.formatClock(minutesOfDay: task.startTimeMinutes))
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                            Text(task.title)
                        }
                    }
                }
            }
            .navigationTitle("Morning kick-off")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Later") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Lock it in") {
                        Task {
                            await model.completeMorningKickoff(intention: intention)
                            dismiss()
                        }
                    }
                }
            }
        }
    }

    private var plannedHours: String {
        let minutes = model.tasksOnSelectedDate.reduce(Int32(0)) { $0 + $1.durationMinutes }
        return minutes < 60 ? "\(minutes)m" : "\(minutes / 60)h \(minutes % 60)m"
    }
}

/// The evening wrap-up: what happened, and one line about it.
struct EveningWrapupView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss
    @State private var reflection = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("How it went") {
                    Text(model.dayProgress.headline)
                        .font(.headline)
                    Text("\(loggedMinutes)m logged against blocks you finished.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Section("Anything worth remembering?") {
                    TextField("One line", text: $reflection, axis: .vertical)
                        .lineLimit(2...4)
                }

                if !unfinished.isEmpty {
                    Section("Not done") {
                        ForEach(unfinished, id: \.id) { task in
                            HStack {
                                Text(task.title)
                                Spacer()
                                Button("Tomorrow") {
                                    Task { await model.deferToTomorrow(task) }
                                }
                                .font(.caption)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Evening wrap-up")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Later") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done for today") {
                        Task {
                            await model.completeEveningWrapup(reflection: reflection)
                            dismiss()
                        }
                    }
                }
            }
        }
    }

    private var unfinished: [TaskBlockEntity] {
        model.tasksOnSelectedDate.filter { !$0.isCompleted }
    }

    private var loggedMinutes: Int32 {
        model.tasksOnSelectedDate.filter(\.isCompleted).reduce(Int32(0)) { $0 + $1.actualMinutesSpent }
    }
}
