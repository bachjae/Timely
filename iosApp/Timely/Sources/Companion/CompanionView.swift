import SwiftUI
import TimelyShared

/// The companion, and the pairing that makes it two people's.
///
/// This is the screen the whole port exists for. The joint mood, the joint score, who is holding
/// the pair back, whether a rescue is worth offering — every one of those is decided by
/// `SharedCompanion` in the shared module, which is the same code the Android app runs. That is
/// not tidiness: a shared pet is only shared if both phones agree about it, and two
/// implementations of "he is only as happy as whoever is having the worse day" will not.
struct CompanionView: View {
    @EnvironmentObject private var model: PlannerModel
    @State private var enteredCode = ""

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(spacing: 10) {
                        TimmyPortrait(mood: sharedState?.mood ?? model.mood, size: 120)
                        Text(model.companionName)
                            .font(.title2.bold())
                        Text(sharedState?.summary ?? "Just you two for now.")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .listRowBackground(Color.clear)
                }

                Section("Streak") {
                    LabeledContent("Current", value: "\(model.profile?.currentStreakDays ?? 0) days")
                    LabeledContent("Best", value: "\(model.profile?.bestStreakDays ?? 0) days")
                    HStack {
                        Text("Freezes")
                        Spacer()
                        // Shown as slots rather than a number: a freeze that only ever appeared as
                        // a toast read as money for nothing.
                        ForEach(0..<Int(StreakEngine.shared.MAX_FREEZES), id: \.self) { index in
                            Text(index < Int(model.profile?.streakFreezes ?? 0) ? "❄️" : "◦")
                        }
                    }
                    Text(StreakEngine.shared.describe(profile: model.profile ?? MascotProfileEntity(id: 0)))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Section("Seeds") {
                    LabeledContent("Banked", value: "🌻 \(model.profile?.seedsAvailable ?? 0)")
                    LabeledContent("Golden", value: "🌟 \(model.profile?.goldenSeeds ?? 0)")
                }

                pairingSection
            }
            .navigationTitle(model.companionName)
        }
    }

    // MARK: - Pairing

    @ViewBuilder
    private var pairingSection: some View {
        if let pairing = model.pairing, !pairing.pairingCode.isEmpty {
            Section("Shared with \(pairing.partnerName.isEmpty ? "…" : pairing.partnerName)") {
                LabeledContent("Code", value: pairing.pairingCode)

                if let state = sharedState {
                    LabeledContent("Together", value: "\(state.jointProgress)% of the day")
                    if let struggling = state.needsAttentionFrom {
                        Text("\(struggling) could use a nudge.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                // Says so plainly rather than leaving somebody waiting for a partner who cannot
                // arrive. The transport is not built yet — see CompanionSync.
                Label(
                    "Nothing reaches another phone yet. The rules are here; the connection isn't.",
                    systemImage: "exclamationmark.triangle"
                )
                .font(.caption)
                .foregroundStyle(.orange)

                Button("Unpair", role: .destructive) {
                    Task { try? await model.unpair() }
                }
            }
        } else {
            Section("Share \(model.companionName)") {
                Text("One companion, two people. He is only ever as happy as whoever is having the worse day — which is the point.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                TextField("Enter their code", text: $enteredCode)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()

                Button("Pair") {
                    Task { try? await model.pair(code: enteredCode) }
                }
                .disabled(!PairingCode.shared.isValid(raw: enteredCode))

                Button("Create a code instead") {
                    Task { try? await model.createPairingCode() }
                }
            }
        }
    }

    // MARK: - Derived

    /// The joint state, from the shared rules. Nil until a pairing exists.
    private var sharedState: SharedState? {
        guard let pairing = model.pairing, !pairing.pairingCode.isEmpty else { return nil }

        let mine = DaySummary(
            displayName: pairing.myName.isEmpty ? "You" : pairing.myName,
            dateString: model.today,
            completedCount: model.dayProgress.done,
            totalCount: model.dayProgress.total,
            overdueCount: model.dayProgress.overdue,
            progressPercent: Int32(model.dayProgress.fraction * 100),
            updatedAtMillis: CalendarDate.shared.nowMillis(),
            streakDays: model.profile?.currentStreakDays ?? 0,
            streakFreezes: model.profile?.streakFreezes ?? 0
        )

        let partner: DaySummary? = pairing.partnerName.isEmpty ? nil : DaySummary(
            displayName: pairing.partnerName,
            dateString: pairing.partnerDateString,
            completedCount: pairing.partnerCompleted,
            totalCount: pairing.partnerTotal,
            overdueCount: pairing.partnerOverdue,
            progressPercent: pairing.partnerProgress,
            updatedAtMillis: pairing.partnerUpdatedAtMillis,
            streakDays: pairing.partnerStreakDays,
            streakFreezes: pairing.partnerStreakFreezes
        )

        return SharedCompanion.shared.evaluate(
            mine: mine,
            partner: partner,
            nowMillis: CalendarDate.shared.nowMillis()
        )
    }
}
