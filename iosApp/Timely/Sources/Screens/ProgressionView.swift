import SwiftUI
import TimelyShared

/// Quests, badges, the wager and the room — everything the companion tab holds beyond his face.
///
/// Every number here is derived from real schedule data by the shared module. That was a deliberate
/// constraint from the start and it is worth restating: a badge for a thing you did not do, or a
/// quest that cannot be checked, makes the whole layer decorative, and people can tell.
struct ProgressionView: View {
    @EnvironmentObject private var model: PlannerModel

    private var quests: [DailyQuests.QuestProgress] {
        DailyQuests.shared.evaluate(
            dateString: model.today,
            context: QuestContext(
                tasks: model.allTasks.filter { $0.dateString == model.today && !$0.isBacklog },
                ritual: model.todayRitual,
                nowMinutes: model.nowMinutes,
                travelMinutes: 0
            )
        )
    }

    var body: some View {
        List {
            Section("Today's quests") {
                Text("Three, drawn from a pool of fifteen and checked against what you actually scheduled. Clear all three for a golden seed.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                ForEach(quests, id: \.quest.id) { progress in
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: progress.isComplete ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(progress.isComplete ? Color.green : Color.secondary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(progress.quest.title)
                                .font(.subheadline.weight(.medium))
                                .strikethrough(progress.isComplete)
                            Text(progress.quest.detail)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("🌻 \(progress.quest.seeds)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }

            WagerSection()

            Section("Badges") {
                let earned = model.earnedBadgeIds
                ForEach(BadgeCatalog.shared.ALL, id: \.id) { badge in
                    HStack(spacing: 10) {
                        Text(badge.emoji)
                            .font(.title3)
                            .opacity(earned.contains(badge.id) ? 1 : 0.25)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(badge.title).font(.subheadline.weight(.medium))
                            Text(badge.detail).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if earned.contains(badge.id) {
                            Text("🌟 \(badge.goldenSeeds)").font(.caption)
                        }
                    }
                    .opacity(earned.contains(badge.id) ? 1 : 0.6)
                }
            }
        }
        .navigationTitle("Progress")
    }
}

/// Staking seeds on clearing tomorrow.
///
/// Tomorrow, never today. A bet on a day already underway is a report rather than a promise — and
/// placed in the evening, once the day has gone well, it is free money. That was a real hole.
private struct WagerSection: View {
    @EnvironmentObject private var model: PlannerModel

    var body: some View {
        Section("Back yourself — tomorrow") {
            if let wager = model.tomorrowsWager {
                Text("\(wager.stakedSeeds) seeds staked on clearing tomorrow's \(wager.blocksAtStake) blocks. Settles once the day is over.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else if model.tomorrowBlockCount < DayWager.shared.MIN_BLOCKS_TO_WAGER {
                Text("Plan at least \(DayWager.shared.MIN_BLOCKS_TO_WAGER) blocks for tomorrow and you can bet on clearing them.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                Text("Stake seeds on finishing tomorrow's \(model.tomorrowBlockCount) blocks. Clear them and you get double back — miss, and they're gone. Betting the night before is the point: it prices the plan while you can still make it honest.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                HStack(spacing: 10) {
                    ForEach(DayWager.shared.STAKE_OPTIONS, id: \.self) { stake in
                        Button("🌻 \(stake)") {
                            Task { await model.placeWager(stake: stake.int32Value) }
                        }
                        .buttonStyle(.bordered)
                        .frame(maxWidth: .infinity)
                    }
                }
            }

            if let today = model.todaysWager {
                Text(
                    !today.isSettled
                        ? "Riding today: \(today.stakedSeeds) seeds on \(today.blocksAtStake) blocks."
                        : (today.wasWon
                            ? "You cleared today. \(today.stakedSeeds * DayWager.shared.PAYOUT_MULTIPLIER) seeds came back."
                            : "Today didn't land. \(today.stakedSeeds) seeds gone.")
                )
                .font(.caption2)
                .foregroundStyle(.secondary)
            }
        }
    }
}
