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
                    if state.someoneWasCarried {
                        // The carry is said out loud in both directions. Being covered for is the
                        // moment the feature earns its keep; covering for someone is worth being
                        // told you did.
                        Text(state.summary)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    } else if let struggling = state.needsAttentionFrom {
                        Text("\(struggling) could use a nudge.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                // Where they are in time. Drawn only when it is a different answer, so a pair in
                // one house never reads a line about time zones.
                if !timeZoneLine.isEmpty {
                    Label(timeZoneLine, systemImage: "clock")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            theirDaySection(pairing)
            weSection(pairing)
            handoffSection
            memoriesSection

            Section("Reaching \(partnerName)") {
                if let blocked = nudgeBlockedReason {
                    // Said plainly, and without saying what they are doing. "It's 2am there" is a
                    // reason; "they're in a meeting" would be somebody else's business.
                    Text(blocked).font(.caption).foregroundStyle(.orange)
                }
                Button("👉 Nudge · 🌻 \(CompanionActionNudge.companion.COST_SEEDS)") {
                    Task { await model.nudge() }
                }
                .disabled(nudgeBlockedReason != nil)

                Button("💭 Say hello · free") {
                    Task { await model.sayHello() }
                }
                .disabled(nudgeBlockedReason != nil)

                Button("🛟 Rescue their run · 🌻 \(CompanionActionRescue.shared.COST_SEEDS)") {
                    Task { await model.rescue() }
                }
                .disabled(!canRescue)
            }

            Section("What \(partnerName) can see") {
                Picker("They see", selection: sharingBinding(pairing)) {
                    Text("How the day's going").tag("COUNTS")
                    Text("When I'm free").tag("BUSY")
                    Text("What's on my day").tag("TITLES")
                }
                Text(sharingExplanation(pairing.sharingLevel))
                    .font(.caption)
                    .foregroundStyle(.secondary)

                Toggle("Don't disturb me at night", isOn: quietBinding(pairing))
                Text("\(CalendarDate.shared.formatClock(minutesOfDay: pairing.quietStartMinutes)) to \(CalendarDate.shared.formatClock(minutesOfDay: pairing.quietEndMinutes)), your time. Their phone refuses to poke you inside it.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section {
                Button("Unpair", role: .destructive) {
                    Task { try? await model.unpair() }
                }
            }
        } else {
            Section("Share \(model.companionName)") {
                Text("One companion, two people. A good day of yours lifts a bad one of theirs — for a few days, not for ever.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                TextField("Their code or link", text: $enteredCode)
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    // Tolerant of a pasted link as well as six typed characters: the two are the
                    // same intent, and refusing one of them is friction for no reason.
                    .onChange(of: enteredCode) { _, typed in
                        if let code = PairingLink.shared.decode(raw: typed), code != typed {
                            enteredCode = code
                        }
                    }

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

    /// Their day as a bar, and the times neither of you is busy.
    ///
    /// The reason the shape of a day is shared at all: it replaces the exchange of six messages
    /// that ends in "8?" "can't, 9?" — without either person handing over what they are doing.
    @ViewBuilder
    private func theirDaySection(_ pairing: CompanionPairingEntity) -> some View {
        let taken = partnerDayInMyClock(pairing).filter { $0.dayOffset == 0 }
        let free = bothFreeWindows(pairing)

        if !taken.isEmpty || !free.isEmpty {
            Section("\(partnerName)'s day, in your time") {
                GeometryReader { geometry in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.secondary.opacity(0.15))
                        ForEach(Array(taken.enumerated()), id: \.offset) { _, span in
                            let start = fraction(span.startMinutes)
                            let end = fraction(span.endMinutes)
                            if end > start {
                                Rectangle()
                                    // A block you are both in is drawn as yours, not as a wall:
                                    // "we're both at dinner" is a different fact from "they're
                                    // unavailable".
                                    .fill(span.isShared ? Color.accentColor : Color.secondary)
                                    .frame(width: (end - start) * geometry.size.width)
                                    .offset(x: start * geometry.size.width)
                            }
                        }
                    }
                }
                .frame(height: 16)

                Text(free.isEmpty
                    ? "Nothing lines up today."
                    : "Both free: " + free.prefix(3).map {
                        "\(CalendarDate.shared.formatClock(minutesOfDay: $0.startMinutes))–\(CalendarDate.shared.formatClock(minutesOfDay: $0.endMinutes))"
                    }.joined(separator: ", "))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// What the two of them have done, as one set of numbers.
    ///
    /// Nothing here ranks them. Every figure goes up when either person does something, and none
    /// can be read as a verdict on the other — which is the difference between an app two people
    /// keep and one they quietly stop opening.
    @ViewBuilder
    private func weSection(_ pairing: CompanionPairingEntity) -> some View {
        Section("The two of you") {
            LabeledContent("Together", value: "\(pairing.sharedStreakDays) days running")
            LabeledContent("Shared days", value: "\(pairing.sharedDays)")
            LabeledContent(
                "\(model.companionName) is level",
                value: "\(SharedGrowth.shared.levelFor(sharedDays: pairing.sharedDays))"
            )
            Text(SharedGrowth.shared.describe(sharedDays: pairing.sharedDays, name: model.companionName))
                .font(.caption)
                .foregroundStyle(.secondary)

            LabeledContent("The jar", value: "🌻 \(pairing.jarSeeds)")
            Text(jar(pairing).describe(partnerName: partnerName))
                .font(.caption)
                .foregroundStyle(.secondary)
            Button("Add 🌻 5 to the jar") {
                Task { await model.contributeToJar(seeds: 5) }
            }
            .disabled((model.profile?.seedsAvailable ?? 0) < 5)
        }
    }

    /// Offers waiting to be answered. Accepting one is the only way it becomes a real block.
    @ViewBuilder
    private var handoffSection: some View {
        if !model.openHandoffs.isEmpty {
            Section("Asked") {
                ForEach(model.openHandoffs, id: \.id) { offer in
                    VStack(alignment: .leading, spacing: 6) {
                        Text(offer.isMine ? "You asked: \(offer.title)" : "\(offer.fromName) asked: \(offer.title)")
                            .font(.subheadline)
                        if offer.isMine {
                            Text("Waiting on them. They can say no.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            HStack(spacing: 16) {
                                Button("Take it on") { Task { await model.acceptHandoff(id: offer.id) } }
                                Button("Not this time") { Task { await model.declineHandoff(id: offer.id) } }
                                    .foregroundStyle(.secondary)
                            }
                            .buttonStyle(.borderless)
                        }
                    }
                }
            }
        }
    }

    /// Things that happened to the two of them, kept. Detected from real days only.
    @ViewBuilder
    private var memoriesSection: some View {
        if !model.sharedMemories.isEmpty {
            Section("On the shelf") {
                ForEach(model.sharedMemories.suffix(4), id: \.kind) { memory in
                    Text(memory.caption).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    // MARK: - Derived

    private var partnerName: String {
        let name = model.pairing?.partnerName ?? ""
        return name.isEmpty ? "them" : name
    }

    /// My own offset from UTC, in minutes, read now rather than stored so it follows travel.
    private var myUtcOffsetMinutes: Int32 {
        Int32(TimeZone.current.secondsFromGMT() / 60)
    }

    private var timeZoneLine: String {
        guard let pairing = model.pairing, !pairing.partnerName.isEmpty else { return "" }
        guard pairing.partnerUtcOffsetMinutes != myUtcOffsetMinutes else { return "" }
        let difference = FreeBusy.shared.describeDifference(
            theirUtcOffsetMinutes: pairing.partnerUtcOffsetMinutes,
            myUtcOffsetMinutes: myUtcOffsetMinutes,
            theirName: pairing.partnerName
        )
        let theirClock = FreeBusy.shared.theirClockNow(
            myMinutesOfDay: model.minuteOfDay,
            myUtcOffsetMinutes: myUtcOffsetMinutes,
            theirUtcOffsetMinutes: pairing.partnerUtcOffsetMinutes
        )
        return difference + " It's \(CalendarDate.shared.formatClock(minutesOfDay: theirClock)) there."
    }

    private func partnerDayInMyClock(_ pairing: CompanionPairingEntity) -> [TranslatedSpan] {
        FreeBusy.shared.translate(
            spans: model.partnerBusySpans,
            theirUtcOffsetMinutes: pairing.partnerUtcOffsetMinutes,
            myUtcOffsetMinutes: myUtcOffsetMinutes
        )
    }

    private func bothFreeWindows(_ pairing: CompanionPairingEntity) -> [BusySpan] {
        FreeBusy.shared.bothFree(
            mine: model.myBusySpans,
            theirsTranslated: partnerDayInMyClock(pairing),
            windowStart: model.settings?.dayStartMinutes ?? 480,
            windowEnd: model.settings?.dayEndMinutes ?? 1290,
            minimumMinutes: 30
        )
    }

    private func fraction(_ minutes: Int32) -> CGFloat {
        let start = CGFloat(model.settings?.dayStartMinutes ?? 480)
        let end = CGFloat(model.settings?.dayEndMinutes ?? 1290)
        let span = max(end - start, 1)
        return min(max((CGFloat(minutes) - start) / span, 0), 1)
    }

    private func jar(_ pairing: CompanionPairingEntity) -> SeedJar {
        SeedJar(
            total: pairing.jarSeeds,
            myContribution: pairing.myJarContribution,
            partnerContribution: pairing.partnerJarContribution
        )
    }

    /// Why a poke cannot go right now, or nil when it can.
    private var nudgeBlockedReason: String? {
        guard let pairing = model.pairing, !pairing.partnerName.isEmpty else { return nil }
        let verdict = Nudges.shared.verdict(
            action: CompanionActionNudge(message: ""),
            partnerName: pairing.partnerName,
            availability: PartnerAvailability(
                quietHours: QuietHours(
                    enabled: pairing.partnerQuietEnabled,
                    startMinutes: pairing.partnerQuietStartMinutes,
                    endMinutes: pairing.partnerQuietEndMinutes
                ),
                utcOffsetMinutes: pairing.partnerUtcOffsetMinutes,
                focusUntilMinutes: pairing.partnerFocusUntilMinutes
            ),
            history: NudgeHistory(
                sentToday: pairing.nudgesSentOnDate == model.today ? pairing.nudgesSentToday : 0,
                lastSentAtMillis: pairing.lastNudgeAtMillis
            ),
            nowMillis: CalendarDate.shared.nowMillis(),
            myMinutesOfDay: model.minuteOfDay,
            myUtcOffsetMinutes: myUtcOffsetMinutes
        )
        return (verdict as? NudgesVerdictBlocked)?.reason
    }

    private var canRescue: Bool {
        SharedCompanion.shared.canRescue(
            partner: partnerSummary,
            mySeeds: model.profile?.seedsAvailable ?? 0
        )
    }

    private func sharingBinding(_ pairing: CompanionPairingEntity) -> Binding<String> {
        Binding(
            get: { pairing.sharingLevel },
            set: { level in Task { await model.setSharingLevel(level) } }
        )
    }

    private func quietBinding(_ pairing: CompanionPairingEntity) -> Binding<Bool> {
        Binding(
            get: { pairing.quietHoursEnabled },
            set: { on in Task { await model.setQuietHoursEnabled(on) } }
        )
    }

    private func sharingExplanation(_ level: String) -> String {
        switch level {
        case "COUNTS": return "\(partnerName) sees 3 of 5 done. Nothing else."
        case "TITLES": return "They see what each block is called."
        default: return "They see when you're busy, never what with."
        }
    }

    /// The joint state, from the shared rules. Nil until a pairing exists.
    private var sharedState: SharedState? {
        guard let pairing = model.pairing, !pairing.pairingCode.isEmpty else { return nil }

        return SharedCompanion.shared.evaluate(
            mine: mySummary,
            partner: partnerSummary,
            nowMillis: CalendarDate.shared.nowMillis(),
            // How many days running one of them has already been carried. The lift shrinks to
            // nothing at three, which is what stops it becoming the arrangement.
            carriedDaysRunning: pairing.carriedDays
        )
    }

    private var mySummary: DaySummary {
        let pairing = model.pairing
        return DaySummary(
            displayName: (pairing?.myName.isEmpty ?? true) ? "You" : pairing!.myName,
            dateString: model.today,
            completedCount: model.dayProgress.done,
            totalCount: model.dayProgress.total,
            overdueCount: model.dayProgress.overdue,
            progressPercent: Int32(model.dayProgress.fraction * 100),
            updatedAtMillis: CalendarDate.shared.nowMillis(),
            streakDays: model.profile?.currentStreakDays ?? 0,
            streakFreezes: model.profile?.streakFreezes ?? 0,
            utcOffsetMinutes: myUtcOffsetMinutes,
            sharingLevel: SharingLevel.companion.entries.first { $0.name == (pairing?.sharingLevel ?? "BUSY") } ?? .busy,
            busy: model.myBusySpans,
            quietHours: QuietHours(
                enabled: pairing?.quietHoursEnabled ?? true,
                startMinutes: pairing?.quietStartMinutes ?? 1320,
                endMinutes: pairing?.quietEndMinutes ?? 420
            ),
            focusUntilMinutes: -1
        )
    }

    private var partnerSummary: DaySummary? {
        guard let pairing = model.pairing, !pairing.partnerName.isEmpty else { return nil }
        return DaySummary(
            displayName: pairing.partnerName,
            dateString: pairing.partnerDateString,
            completedCount: pairing.partnerCompleted,
            totalCount: pairing.partnerTotal,
            overdueCount: pairing.partnerOverdue,
            progressPercent: pairing.partnerProgress,
            updatedAtMillis: pairing.partnerUpdatedAtMillis,
            streakDays: pairing.partnerStreakDays,
            streakFreezes: pairing.partnerStreakFreezes,
            utcOffsetMinutes: pairing.partnerUtcOffsetMinutes,
            sharingLevel: .busy,
            busy: model.partnerBusySpans,
            quietHours: QuietHours(
                enabled: pairing.partnerQuietEnabled,
                startMinutes: pairing.partnerQuietStartMinutes,
                endMinutes: pairing.partnerQuietEndMinutes
            ),
            focusUntilMinutes: pairing.partnerFocusUntilMinutes
        )
    }
}
