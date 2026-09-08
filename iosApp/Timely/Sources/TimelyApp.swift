import SwiftUI
import TimelyShared

/// The app.
///
/// Five tabs, matching Android, because the two are meant to feel like one product rather than a
/// port. The centre tab is the companion, which is where the shared pet lives.
@main
struct TimelyApp: App {
    @StateObject private var model = PlannerModel()

    init() {
        Notifications.shared.configure()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .task {
                    // The two shade actions reach the same code a tap in the app does, rather
                    // than a second implementation that can drift from it.
                    Notifications.shared.onComplete = { [weak model] id in
                        await model?.toggleCompletion(taskId: id)
                    }
                    Notifications.shared.onSnooze = { [weak model] id in
                        await model?.snooze(taskId: id)
                    }
                    await model.start()
                }
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var model: PlannerModel

    var body: some View {
        if model.needsOnboarding {
            OnboardingView()
        } else {
            TabView(selection: $model.tab) {
                TodayView()
                    .tabItem { Label("Today", systemImage: "sun.max") }
                    .tag(PlannerModel.Tab.today)

                CalendarView()
                    .tabItem { Label("Calendar", systemImage: "calendar") }
                    .tag(PlannerModel.Tab.calendar)

                CompanionView()
                    .tabItem { Label(model.companionName, systemImage: "heart.circle") }
                    .tag(PlannerModel.Tab.companion)

                ExploreView()
                    .tabItem { Label("Explore", systemImage: "square.grid.2x2") }
                    .tag(PlannerModel.Tab.explore)

                AnalyticsView()
                    .tabItem { Label("Insights", systemImage: "chart.bar") }
                    .tag(PlannerModel.Tab.analytics)

                SettingsView()
                    .tabItem { Label("Settings", systemImage: "gearshape") }
                    .tag(PlannerModel.Tab.settings)
            }
            // Presented from the shell rather than any one tab, so the editor survives a tab
            // change mid-edit and every screen can open it.
            .sheet(isPresented: $model.isEditorOpen) {
                EditBlockView(existing: model.editing)
                    .environmentObject(model)
            }
            .sheet(item: $model.focusing) { task in
                FocusView(task: task)
                    .environmentObject(model)
            }
            .sheet(isPresented: $model.isTemplatesOpen) {
                DayTemplatesView().environmentObject(model)
            }
            .sheet(isPresented: $model.isSyncHubOpen) {
                SyncHubView().environmentObject(model)
            }
            .sheet(isPresented: $model.isMorningKickoffOpen) {
                MorningKickoffView().environmentObject(model)
            }
            .sheet(isPresented: $model.isEveningWrapupOpen) {
                EveningWrapupView().environmentObject(model)
            }
            // One place for every message, with Undo attached when the message came from a
            // deletion. The snapshot dies with the alert, which is the honest lifetime for it.
            .alert(
                model.message ?? "",
                isPresented: Binding(
                    get: { model.message != nil },
                    set: { if !$0 { model.message = nil; model.undoable = nil } }
                )
            ) {
                if model.undoable != nil {
                    Button("Undo") { Task { await model.undoDelete() } }
                }
                Button("OK", role: .cancel) { model.undoable = nil }
            }
        }
    }
}
