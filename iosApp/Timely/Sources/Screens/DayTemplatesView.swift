import SwiftUI
import TimelyShared

/// Days worth repeating, saved and laid down again.
///
/// Most weeks are not novel: the same Tuesday gets rebuilt block by block, and that rebuilding is
/// the friction that stops people planning at all. Applying is additive — anything that would land
/// on top of existing work is skipped and reported, because wiping someone's Thursday because they
/// tapped a template is not recoverable.
struct DayTemplatesView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss

    @State private var name = ""
    @State private var slice = Slice.wholeDay
    @State private var anchorHour = 7

    enum Slice: String, CaseIterable {
        case wholeDay = "Whole day"
        case morning = "Morning"
        case evening = "Evening"

        var range: (Int32, Int32) {
            switch self {
            case .wholeDay: return (0, 24 * 60)
            case .morning: return (0, 12 * 60)
            case .evening: return (17 * 60, 24 * 60)
            }
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section("Save this day") {
                    TextField("Name it — \"Gym day\", \"Deep work\"", text: $name)

                    Picker("Covering", selection: $slice) {
                        ForEach(Slice.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)

                    Button("Save") {
                        Task {
                            await model.saveDayAsTemplate(
                                name: name,
                                from: slice.range.0,
                                to: slice.range.1
                            )
                            dismiss()
                        }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || model.tasksOnSelectedDate.isEmpty)
                }

                if model.dayTemplates.contains(where: \.isPartial) {
                    Section("A part-day template starts at") {
                        Picker("Start", selection: $anchorHour) {
                            ForEach([6, 7, 8, 9, 18], id: \.self) { Text("\($0):00").tag($0) }
                        }
                        .pickerStyle(.segmented)
                    }
                }

                Section("Saved") {
                    if model.dayTemplates.isEmpty {
                        Text("No saved days yet. Build a day you'd happily repeat, then save it here.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(model.dayTemplates, id: \.id) { template in
                        Button {
                            Task {
                                await model.applyTemplate(
                                    template,
                                    // A whole day keeps the hours it was saved with; a slice is a
                                    // shape and lands where you say.
                                    anchorMinutes: template.isPartial ? Int32(anchorHour * 60) : nil
                                )
                                dismiss()
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(template.name)
                                Text(
                                    (template.isPartial ? "Part of a day · " : "")
                                    + "Tap to add"
                                    + (template.timesUsed > 0 ? " · used \(template.timesUsed) times" : "")
                                )
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            }
                        }
                        .swipeActions {
                            Button("Delete", role: .destructive) {
                                Task { await model.deleteTemplate(template) }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Saved days")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
        }
    }
}
