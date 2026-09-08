import SwiftUI
import TimelyShared

/// One typed line instead of a form.
///
/// The interpretation is shown before anything is saved, and that is the whole design: a parser
/// guessing silently is worse than a form, because a wrong time reads exactly like a right one
/// until the morning it matters.
struct QuickAddRow: View {
    @Binding var text: String
    let preview: QuickAddParser.Parsed?
    let today: String
    let onSubmit: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                TextField("gym 7pm 1h · dentist tue 2:30 · email 30m", text: $text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit(onSubmit)

                Button(action: onSubmit) {
                    Image(systemName: "arrow.forward.circle.fill")
                }
                .disabled(preview?.isUsable != true)
            }

            if let preview, preview.isUsable {
                Text(describe(preview))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// The parse, in words — including what was *not* found, since that is what the user needs.
    private func describe(_ parsed: QuickAddParser.Parsed) -> String {
        let day = parsed.dateString == today ? "Today" : CalendarDate.shared.shortDayAndNumber(dateString: parsed.dateString)
        let time = parsed.startMinutes.map { CalendarDate.shared.formatClock(minutesOfDay: $0.int32Value) }
            ?? "Timely picks a time"
        let length = parsed.durationMinutes.map { minutes -> String in
            let value = minutes.int32Value
            return value < 60 ? "\(value)m" : (value % 60 == 0 ? "\(value / 60)h" : "\(value / 60)h \(value % 60)m")
        } ?? "default length"
        let category = parsed.category.map { " · \($0)" } ?? ""
        return "\(parsed.title) · \(day) · \(time) · \(length)\(category)"
    }
}
