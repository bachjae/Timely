import SwiftUI
import TimelyShared

/// Seven days, so moving between them is a tap rather than a picker.
struct WeekStrip: View {
    @Binding var selected: String
    let today: String

    private var days: [String] {
        // Three back, today, three forward — enough to plan around without becoming a calendar.
        (-3...3).map { CalendarDate.shared.offset(dateString: today, days: Int32($0)) }
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(days, id: \.self) { day in
                    Button {
                        selected = day
                    } label: {
                        VStack(spacing: 2) {
                            Text(CalendarDate.shared.shortWeekdayLabel(dateString: day))
                                .font(.caption2)
                            Text("\(CalendarDate.shared.dayOfMonth(dateString: day))")
                                .font(.headline)
                        }
                        .frame(width: 44, height: 56)
                        .background(
                            day == selected ? Color.accentColor : Color(.secondarySystemBackground),
                            in: RoundedRectangle(cornerRadius: 12)
                        )
                        .foregroundStyle(day == selected ? .white : .primary)
                        .overlay(alignment: .bottom) {
                            if day == today && day != selected {
                                Circle().fill(Color.accentColor).frame(width: 4, height: 4).padding(.bottom, 4)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
        }
    }
}
