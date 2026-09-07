import SwiftUI
import TimelyShared

/// The app.
///
/// Five tabs, matching Android, because the two are meant to feel like one product rather than a
/// port. The centre tab is the companion, which is where the shared pet lives.
@main
struct TimelyApp: App {
    @StateObject private var model = PlannerModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .task { await model.start() }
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

                AnalyticsView()
                    .tabItem { Label("Insights", systemImage: "chart.bar") }
                    .tag(PlannerModel.Tab.analytics)

                SettingsView()
                    .tabItem { Label("Settings", systemImage: "gearshape") }
                    .tag(PlannerModel.Tab.settings)
            }
        }
    }
}
