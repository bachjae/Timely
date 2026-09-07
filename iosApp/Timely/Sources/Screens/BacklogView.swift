import SwiftUI
import TimelyShared

/// Everything with no time on it yet.
///
/// A backlog is where intentions go to die, so the useful action is not "look at them" but "put
/// them somewhere": fill-the-gaps slots them into the free space in a day, and a single item can
/// be placed at the nearest genuinely free time.
struct BacklogView: View {
    @EnvironmentObject private var model: PlannerModel

    var body: some View {
        List {
            if model.backlog.isEmpty {
                ContentUnavailableView(
                    "Nothing waiting",
                    systemImage: "tray",
                    description: Text("Anything you add without a time lands here.")
                )
            } else {
                Section {
                    Button {
                        Task { await model.fillGaps() }
                    } label: {
                        Label("Fill my gaps", systemImage: "arrow.down.to.line")
                    }
                } footer: {
                    Text("Longest task first, into the tightest gap that holds it. Nothing already scheduled moves, and nothing lands in a time that has already gone.")
                }

                Section("Waiting") {
                    ForEach(model.backlog, id: \.id) { task in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(task.title)
                            Text("\(task.category) · \(task.durationMinutes)m")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button("Delete", role: .destructive) {
                                Task { await model.delete(task) }
                            }
                            Button("Schedule") {
                                Task { await model.placeOnSelectedDay(task) }
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle("Unscheduled")
    }
}
