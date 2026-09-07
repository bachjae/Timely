import SwiftUI
import TimelyShared

/// The day as an hour grid, matching the Android calendar tab.
struct CalendarView: View {
    @EnvironmentObject private var model: PlannerModel

    /// Only the hours worth drawing. A grid that starts at midnight is mostly empty and pushes the
    /// day itself off the screen.
    private var hours: [Int32] {
        let blocks = model.tasksOnSelectedDate
        let settings = model.settings ?? AppSettingsEntity(id: 0)
        let earliest = min(blocks.map(\.startTimeMinutes).min() ?? settings.dayStartMinutes, settings.dayStartMinutes) / 60
        let latest = max(
            blocks.map { $0.startTimeMinutes + $0.durationMinutes }.max() ?? settings.dayEndMinutes,
            settings.dayEndMinutes
        ) / 60
        return Array(earliest...min(23, latest + 1))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                WeekStrip(selected: $model.selectedDate, today: model.today)
                    .padding(.vertical, 8)

                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(hours, id: \.self) { hour in
                        HourRow(
                            hour: hour,
                            tasks: model.tasksOnSelectedDate.filter { $0.startTimeMinutes / 60 == hour },
                            isNow: model.selectedDate == model.today && model.nowMinutes / 60 == hour,
                            items: model.blockItems,
                            expandedIds: model.expandedBlockIds,
                            onToggleExpanded: { model.toggleExpanded($0) },
                            onToggleCompletion: { task in Task { await model.toggleCompletion(task) } },
                            onToggleItem: { item, done in Task { await model.toggleItem(item, done: done) } }
                        )
                    }
                }
                .padding(.horizontal, 16)
            }
            .navigationTitle("Calendar")
        }
    }
}

private struct HourRow: View {
    let hour: Int32
    let tasks: [TaskBlockEntity]
    let isNow: Bool
    let items: [Int64: [BlockItemEntity]]
    let expandedIds: Set<Int64>
    let onToggleExpanded: (Int64) -> Void
    let onToggleCompletion: (TaskBlockEntity) -> Void
    let onToggleItem: (BlockItemEntity, Bool) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Text(CalendarDate.shared.formatClock(minutesOfDay: hour * 60))
                .font(.caption2)
                .foregroundStyle(isNow ? Color.accentColor : .secondary)
                .frame(width: 62, alignment: .trailing)
                .padding(.top, 6)

            VStack(alignment: .leading, spacing: 6) {
                if tasks.isEmpty {
                    Rectangle()
                        .fill(Color(.separator).opacity(0.4))
                        .frame(height: 1)
                        .padding(.vertical, 16)
                } else {
                    ForEach(tasks, id: \.id) { task in
                        BlockCard(
                            task: task,
                            items: items[task.id] ?? [],
                            expanded: expandedIds.contains(task.id),
                            onToggleExpanded: { onToggleExpanded(task.id) },
                            onToggleCompletion: { onToggleCompletion(task) },
                            onToggleItem: onToggleItem
                        )
                        .padding(10)
                        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12))
                    }
                }
            }
        }
    }
}
