import SwiftUI
import TimelyShared

/// Settings, on the same persisted row Android uses.
struct SettingsView: View {
    @EnvironmentObject private var model: PlannerModel

    @State private var exportUrl: URL?

    private var settings: AppSettingsEntity { model.settings ?? AppSettingsEntity(id: 0) }

    var body: some View {
        NavigationStack {
            List {
                Section("Your day") {
                    LabeledContent(
                        "Working hours",
                        value: "\(CalendarDate.shared.formatClock(minutesOfDay: settings.dayStartMinutes)) – \(CalendarDate.shared.formatClock(minutesOfDay: settings.dayEndMinutes))"
                    )
                    Text(WeeklyHours.shared.summarise(
                        hours: WeeklyHours.shared.parse(settings: settings),
                        formatTime: { CalendarDate.shared.formatClock(minutesOfDay: $0 as! Int32) }
                    ))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }

                Section("Reminders") {
                    Toggle("Notifications", isOn: binding(\.notificationsEnabled) { $0.doCopy(notificationsEnabled: $1) })
                    Toggle("Block reminders", isOn: binding(\.taskRemindersEnabled) { $0.doCopy(taskRemindersEnabled: $1) })
                        .disabled(!settings.notificationsEnabled)
                    Toggle("\(model.companionName)'s nudges", isOn: binding(\.moodNudgesEnabled) { $0.doCopy(moodNudgesEnabled: $1) })
                        .disabled(!settings.notificationsEnabled)
                }

                Section("Where you are") {
                    Toggle(
                        "Check where I am",
                        isOn: Binding(
                            get: { settings.locationAwareRemindersEnabled },
                            set: { wanted in
                                Task {
                                    await model.saveSettings(settings.doCopy(locationAwareRemindersEnabled: wanted))
                                    if wanted { WhereYouAre.shared.requestPermission() }
                                }
                            }
                        )
                    )
                    Text(WhereYouAre.shared.hasPermission
                         ? "A departure alert stays quiet when you're already there, and warns you when you're further out than the journey assumed. Nothing is stored — a reading decides one alert and is discarded."
                         : "Location is off for Timely, so this does nothing. Departure alerts still follow the clock, exactly as before.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Section("Export") {
                    if let url = exportUrl {
                        ShareLink(item: url) { Label("Share the CSV", systemImage: "square.and.arrow.up") }
                    }
                    Button("Build a CSV of everything") { exportUrl = model.exportCsv() }
                }

                Section("Your data") {
                    Text("Everything is on this phone. Timely has no account, and nothing leaves the device except the map lookups you ask for by typing an address.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Settings")
        }
    }

    /// A toggle bound to one field of the settings row, written back through the store.
    private func binding(
        _ read: @escaping (AppSettingsEntity) -> Bool,
        _ write: @escaping (AppSettingsEntity, Bool) -> AppSettingsEntity
    ) -> Binding<Bool> {
        Binding(
            get: { read(settings) },
            set: { value in Task { await model.saveSettings(write(settings, value)) } }
        )
    }
}
