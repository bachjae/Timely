import SwiftUI
import TimelyShared

/// One block, and whatever is inside it.
///
/// The checklist collapses to a count by default. A day is a summary; five lines per row on every
/// row buries the day itself, which is why Android does the same.
struct BlockCard: View {
    let task: TaskBlockEntity
    let items: [BlockItemEntity]
    let expanded: Bool
    let onToggleExpanded: () -> Void
    let onToggleCompletion: () -> Void
    let onToggleItem: (BlockItemEntity, Bool) -> Void

    /// Where each timed item falls inside the block, travel included. Computed by the shared
    /// engine, so two items in the same place share one journey rather than being charged twice.
    private var itinerary: BlockItinerary.Itinerary? {
        items.isEmpty ? nil : BlockItinerary.shared.layOut(
            parent: task,
            items: items,
            startingAt: task.location
        )
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                Button(action: onToggleCompletion) {
                    Image(systemName: task.isCompleted ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(task.isCompleted ? Color.green : Color.secondary)
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 3) {
                    Text(task.title)
                        .font(.body.weight(.medium))
                        .strikethrough(task.isCompleted)
                        .foregroundStyle(task.isCompleted ? .secondary : .primary)

                    HStack(spacing: 6) {
                        Text(CalendarDate.shared.formatClock(minutesOfDay: task.startTimeMinutes))
                        Text("·")
                        Text(durationLabel)
                        if !task.location.isEmpty {
                            Text("· 📍 \(task.location)")
                                .lineLimit(1)
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)

                    if task.travelTimeMinutes > 0 {
                        Text("🚗 \(task.travelTimeMinutes)m travel · leave \(CalendarDate.shared.formatClock(minutesOfDay: task.startTimeMinutes - task.travelTimeMinutes))")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.blue)
                    }
                }

                Spacer(minLength: 0)

                if Recurrence.shared.isPartOfSeries(block: task) {
                    Image(systemName: "repeat")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .accessibilityLabel("Repeats")
                }
            }

            if !items.isEmpty {
                Button(action: onToggleExpanded) {
                    HStack(spacing: 6) {
                        Text("☰ \(items.filter(\.isDone).count)/\(items.count) inside")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(items.allSatisfy(\.isDone) ? Color.green : Color.secondary)
                        Image(systemName: expanded ? "chevron.up" : "chevron.down")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
                .buttonStyle(.plain)

                if expanded {
                    if let itinerary, !itinerary.fits {
                        Text("⚠ \(itinerary.overflowMinutes)m more than this block holds")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.orange)
                    }

                    // Shown in the order they will actually happen, not the order they were
                    // typed: a task pinned to 2:15 sits where 2:15 falls, and the flexible ones
                    // read in the sequence the block will run them.
                    ForEach(runningOrder, id: \.id) { item in
                        Button {
                            onToggleItem(item, !item.isDone)
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: item.isDone ? "checkmark.square.fill" : "square")
                                    .font(.caption)
                                    .foregroundStyle(item.isDone ? Color.green : Color.secondary)
                                Text(item.title)
                                    .font(.caption)
                                    .strikethrough(item.isDone)
                                    .foregroundStyle(item.isDone ? .secondary : .primary)
                                Spacer(minLength: 4)
                                // A pinned time is a commitment, a flowed one is a consequence.
                                // Drawn differently so a glance tells you which of the two it is.
                                if let clock = clock(for: item) {
                                    Text(clock)
                                        .font(.caption2.weight(
                                            item.hasFixedTime && item.startTimeMinutes >= 0 ? .bold : .regular
                                        ))
                                        .foregroundStyle(
                                            item.hasFixedTime && item.startTimeMinutes >= 0
                                                ? Color.primary
                                                : Color.secondary
                                        )
                                }
                                if let detail = detail(for: item) {
                                    Text(detail)
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(.vertical, 4)
    }

    private var durationLabel: String {
        let hours = task.durationMinutes / 60
        let minutes = task.durationMinutes % 60
        if hours == 0 { return "\(minutes)m" }
        return minutes == 0 ? "\(hours)h" : "\(hours)h \(minutes)m"
    }

    /// The items in the order the block will run them, untimed reminders last.
    private var runningOrder: [BlockItemEntity] {
        guard let itinerary else { return items.sorted { $0.orderIndex < $1.orderIndex } }
        return itinerary.placements.map(\.item) + itinerary.untimed
    }

    /// The minute a timed item falls on. Nothing for an untimed reminder — it has no minute to
    /// report, and inventing one would be a lie about the plan.
    private func clock(for item: BlockItemEntity) -> String? {
        guard let placement = itinerary?.placements.first(where: { $0.item.id == item.id }) else {
            return nil
        }
        return CalendarDate.shared.formatClock(minutesOfDay: placement.startMinutes)
    }

    /// What it cost to get there, and where "there" is.
    private func detail(for item: BlockItemEntity) -> String? {
        let placement = itinerary?.placements.first { $0.item.id == item.id }
        var parts: [String] = []
        if let travel = placement?.travelBeforeMinutes, travel > 0 { parts.append("+\(travel)m") }
        if !item.location.isEmpty { parts.append(item.location) }
        if let placement, placement.item.durationMinutes > 0 {
            parts.append("\(placement.item.durationMinutes)m")
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}
