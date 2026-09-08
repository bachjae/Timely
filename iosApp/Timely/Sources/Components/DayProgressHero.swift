import SwiftUI
import TimelyShared

/// How much of today is done, as a count rather than a score.
///
/// This replaced a weighted percentage on Android, and the reasoning carries over unchanged: a
/// bare "63%" cannot be checked against anything, and the largest slice of it measured two
/// ceremonies the user had never been shown. "3 of 7 done · 2h 15m left" can be verified against
/// the list underneath it.
struct DayProgressHero: View {
    let greeting: String
    let line: String
    let mood: HamsterMood
    let progress: GamificationEngine.DayProgress
    let streakDays: Int32
    let streakFreezes: Int32

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 16) {
                TimmyPortrait(mood: mood, size: 52)

                VStack(alignment: .leading, spacing: 4) {
                    Text(greeting)
                        .font(.title2.bold())
                        .foregroundStyle(.white)
                    Text(line)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.white.opacity(0.85))
                        .fixedSize(horizontal: false, vertical: true)
                }

                Spacer(minLength: 8)

                if streakDays > 0 || streakFreezes > 0 {
                    VStack(spacing: 2) {
                        Text("🔥 \(streakDays)")
                            .font(.headline.bold())
                            .foregroundStyle(.white)
                        Text(streakFreezes > 0 ? "❄️ \(streakFreezes)" : "day streak")
                            .font(.caption2)
                            .foregroundStyle(.white.opacity(0.7))
                    }
                }

                ZStack {
                    Circle()
                        .stroke(.white.opacity(0.22), lineWidth: 6)
                    Circle()
                        .trim(from: 0, to: CGFloat(max(0, min(1, progress.fraction))))
                        .stroke(.white, style: StrokeStyle(lineWidth: 6, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    Text(progress.ringLabel)
                        .font(.caption.bold())
                        .foregroundStyle(.white)
                }
                .frame(width: 58, height: 58)
            }

            Text(progress.headline)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white.opacity(0.92))

            if progress.overdue > 0 {
                Text("\(progress.overdue) overdue")
                    .font(.caption.bold())
                    .foregroundStyle(Color(red: 1.0, green: 0.79, blue: 0.79))
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.accentColor, in: RoundedRectangle(cornerRadius: 26))
        .padding(.horizontal, 16)
        .padding(.vertical, 6)
    }
}
