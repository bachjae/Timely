import SwiftUI
import TimelyShared

/// First run: working hours, then a name for the companion.
///
/// The name is asked at the end rather than the start, deliberately. It lands better on something
/// you have already watched react to your own schedule than on an unfamiliar animal.
struct OnboardingView: View {
    @EnvironmentObject private var model: PlannerModel
    @State private var step = 0
    @State private var name = "Timmy"
    @State private var startHour = 8.0
    @State private var endHour = 21.5

    var body: some View {
        VStack(spacing: 24) {
            Spacer()

            switch step {
            case 0:
                VStack(spacing: 12) {
                    TimmyPortrait(mood: .flowHappy, size: 140)
                    Text("Timely plans your day around the time you actually have.")
                        .font(.title3.weight(.semibold))
                        .multilineTextAlignment(.center)
                    Text("No account, no cloud. Everything stays on this phone.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }

            case 1:
                VStack(alignment: .leading, spacing: 16) {
                    Text("When are you usually up and about?")
                        .font(.title3.weight(.semibold))
                    LabeledContent("From", value: CalendarDate.shared.formatClock(minutesOfDay: Int32(startHour * 60)))
                    Slider(value: $startHour, in: 4...12, step: 0.25)
                    LabeledContent("Until", value: CalendarDate.shared.formatClock(minutesOfDay: Int32(endHour * 60)))
                    Slider(value: $endHour, in: 15...24, step: 0.25)
                    Text("You can set different hours per weekday later.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

            default:
                VStack(spacing: 12) {
                    TimmyPortrait(mood: .flowHappy, size: 110)
                    Text("What should we call him?")
                        .font(.title3.weight(.semibold))
                    TextField("Timmy", text: $name)
                        .textFieldStyle(.roundedBorder)
                        .multilineTextAlignment(.center)
                    Text("He keeps an eye on your day and speaks up. He is not a butler.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            }

            Spacer()

            Button(step < 2 ? "Next" : "Start") {
                if step < 2 {
                    step += 1
                } else {
                    Task { await model.finishOnboarding(name: name, startHour: startHour, endHour: endHour) }
                }
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
        }
        .padding(32)
    }
}
