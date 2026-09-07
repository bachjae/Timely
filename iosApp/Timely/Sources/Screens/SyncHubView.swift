import SwiftUI
import TimelyShared

/// The calendars this phone already syncs.
///
/// The whole bargain of the feature: whatever you already have — iCloud, Google, Exchange — is on
/// the device, so Timely can read it without an account or a login. Read-only, always; Timely has
/// never written to anyone's calendar.
struct SyncHubView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss

    @State private var calendars: [DeviceCalendarSummary] = []
    @State private var chosen: Set<String> = []
    @State private var hasAccess = false
    @State private var importing = false

    private let reader = DeviceCalendar()

    var body: some View {
        NavigationStack {
            List {
                if !hasAccess {
                    Section {
                        Button("Allow Timely to read your calendars") {
                            Task {
                                hasAccess = await reader.requestAccess()
                                if hasAccess { calendars = reader.calendars() }
                            }
                        }
                    } footer: {
                        Text("Read-only. Timely never adds, edits or deletes anything in your calendar — it only needs to see what is already there.")
                    }
                } else {
                    Section("On this phone") {
                        ForEach(calendars) { calendar in
                            Button {
                                if chosen.contains(calendar.id) { chosen.remove(calendar.id) }
                                else { chosen.insert(calendar.id) }
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(calendar.title)
                                        if !calendar.source.isEmpty {
                                            Text(calendar.source).font(.caption).foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    if chosen.contains(calendar.id) {
                                        Image(systemName: "checkmark").foregroundStyle(Color.accentColor)
                                    }
                                }
                            }
                        }
                    }

                    Section {
                        Button(importing ? "Importing…" : "Import selected") {
                            Task {
                                importing = true
                                await model.importDeviceCalendars(ids: chosen, using: reader)
                                importing = false
                                dismiss()
                            }
                        }
                        .disabled(chosen.isEmpty || importing)
                    } footer: {
                        Text("A week back and a month forward. Back as well as forward, because the weekly review and the streak both read days that have already happened — a day missing its meetings reports as a day nobody planned.")
                    }

                    Section("Privacy") {
                        Toggle(
                            "Show imported events as \"Busy\"",
                            isOn: Binding(
                                get: { model.settings?.privacyMaskingEnabled ?? false },
                                set: { value in
                                    Task {
                                        await model.saveSettings(
                                            (model.settings ?? AppSettingsEntity(id: 0))
                                                .doCopy(privacyMaskingEnabled: value)
                                        )
                                    }
                                }
                            )
                        )
                    }
                }
            }
            .navigationTitle("Calendars")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
            .onAppear {
                hasAccess = reader.hasAccess
                if hasAccess { calendars = reader.calendars() }
            }
        }
    }
}
