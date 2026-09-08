import SwiftUI
import TimelyShared

/// The week, and what the app has learned about how long things take.
///
/// Both come from the shared module, and both are honest about auto-settled days: a passed day's
/// leftovers are marked done as a courtesy and counted as not done here, because that is what
/// happened. A review that congratulates you for days you did not turn up is worth less than none.
struct AnalyticsView: View {
    @EnvironmentObject private var model: PlannerModel

    private var review: WeeklyReview.Review {
        WeeklyReview.shared.build(allTasks: model.allTasks, endDateString: model.today, days: 7)
    }

    private var insights: [DurationLearner.Insight] {
        DurationLearner.shared.highlights(history: model.allTasks)
    }

    var body: some View {
        NavigationStack {
            List {
                Section("Your week") {
                    Text(review.headline())
                        .font(.headline)

                    if review.hasData {
                        HStack(alignment: .bottom, spacing: 10) {
                            ForEach(review.days, id: \.dateString) { day in
                                VStack(spacing: 4) {
                                    Text(day.hasPlan ? "\(Int(day.completionFraction * 100))%" : "—")
                                        .font(.system(size: 9))
                                        .foregroundStyle(.secondary)
                                    ZStack(alignment: .bottom) {
                                        Capsule().fill(Color(.tertiarySystemFill)).frame(width: 18, height: 64)
                                        if day.hasPlan {
                                            Capsule()
                                                .fill(day.completionFraction >= 0.8 ? Color.green : Color.accentColor)
                                                .frame(width: 18, height: max(4, 64 * CGFloat(day.completionFraction)))
                                        }
                                    }
                                    Text(day.label.prefix(3))
                                        .font(.system(size: 9))
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                    }
                }

                if !review.categories.isEmpty {
                    Section("Where the time went") {
                        ForEach(review.categories, id: \.category) { category in
                            VStack(alignment: .leading, spacing: 2) {
                                HStack {
                                    Text(category.category).font(.subheadline.weight(.medium))
                                    Spacer()
                                    if category.actualMinutes > 0 {
                                        Text(category.driftMinutes >= 0 ? "+\(category.driftMinutes)m" : "\(category.driftMinutes)m")
                                            .font(.caption.bold())
                                            .foregroundStyle(category.driftMinutes > 0 ? .orange : .green)
                                    }
                                }
                                Text("\(category.completed)/\(category.planned) done · \(category.plannedMinutes / 60)h \(category.plannedMinutes % 60)m planned")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }

                if !review.slips.isEmpty {
                    Section("Kept getting pushed") {
                        Text("These appeared on several days and were never finished. Usually the block is too big, or it was never really going to happen.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        ForEach(review.slips, id: \.title) { slip in
                            LabeledContent(slip.title, value: "\(slip.timesCarried) days")
                        }
                    }
                }

                if !insights.isEmpty {
                    Section("What things actually take") {
                        Text("Measured from blocks you finished and logged time against — not a guess.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        ForEach(insights, id: \.label) { insight in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(insight.describe()).font(.subheadline)
                                Text("\(insight.medianPlannedMinutes)m planned · \(insight.medianActualMinutes)m actual · \(insight.sampleCount) blocks")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Insights")
        }
    }
}
