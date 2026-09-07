import Foundation
import SwiftUI
import TimelyShared

/// The single place iOS holds app state, mirroring Android's `PlannerViewModel`.
///
/// Every decision here is delegated to the shared module. That is the point of the arrangement:
/// this class knows how to talk to SwiftUI and to the store, and nothing about how a streak works,
/// when a wager settles, or how happy a shared companion should be. When one of those rules
/// changes it changes in one file and both apps follow.
@MainActor
final class PlannerModel: ObservableObject {

    enum Tab: Hashable { case today, calendar, companion, analytics, settings }

    private let store: PlannerStore
    private var refreshTask: Task<Void, Never>?

    @Published var tab: Tab = .today
    @Published var selectedDate: String = CalendarDate.shared.today()
    @Published var allTasks: [TaskBlockEntity] = []
    @Published var blockItems: [Int64: [BlockItemEntity]] = [:]
    @Published var profile: MascotProfileEntity?
    @Published var settings: AppSettingsEntity?
    @Published var pairing: CompanionPairingEntity?
    @Published var message: String?
    @Published var expandedBlockIds: Set<Int64> = []

    /// Minutes since local midnight, ticked once a minute so anything derived from "now" — the
    /// mood, what is overdue, how much of the day is left — follows the clock rather than freezing
    /// at whatever time the screen opened.
    @Published var nowMinutes: Int32 = CalendarDate.shared.nowMinutesOfDay()

    init(store: PlannerStore = SqlitePlannerStore()) {
        self.store = store
    }

    var needsOnboarding: Bool { settings?.onboardingCompleted == false }

    var companionName: String { profile?.name ?? "Timmy" }

    var today: String { CalendarDate.shared.today() }

    var tasksOnSelectedDate: [TaskBlockEntity] {
        allTasks
            .filter { $0.dateString == selectedDate && !$0.isBacklog }
            .sorted { $0.startTimeMinutes < $1.startTimeMinutes }
    }

    var backlog: [TaskBlockEntity] { allTasks.filter(\.isBacklog) }

    /// How much of today is done, and how long the rest needs. Computed by the shared engine, so
    /// it reads identically to the Android hero.
    var dayProgress: GamificationEngine.DayProgress {
        GamificationEngine.shared.computeDayProgress(
            todayTasks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            nowMinutesOfDay: nowMinutes
        )
    }

    var mood: HamsterMood {
        GamificationEngine.shared.evaluateMood(
            todayTasks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            profile: profile ?? MascotProfileEntity(id: 0),
            nowMinutesOfDay: nowMinutes,
            nowMillis: CalendarDate.shared.nowMillis()
        )
    }

    // MARK: - Lifecycle

    func start() async {
        await observe()
        await rollOver()
        startClock()
    }

    private func startClock() {
        refreshTask?.cancel()
        refreshTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 60_000_000_000)
                guard let self else { return }
                await MainActor.run {
                    self.nowMinutes = CalendarDate.shared.nowMinutesOfDay()
                    // A day can roll over under a running app — phones stay awake for days. When
                    // it does, everything keyed on "today" has to be re-closed, exactly as the
                    // Android observer does.
                    if self.selectedDate < CalendarDate.shared.today() {
                        self.selectedDate = CalendarDate.shared.today()
                    }
                }
                await self.rollOver()
            }
        }
    }

    private func observe() async {
        for await tasks in store.observeTasks() {
            allTasks = tasks
        }
    }

    /// Generates repeats, settles days that have finished, and rolls them into the streak.
    ///
    /// One call into the shared module, in the order that matters — see `PlannerRules`.
    func rollOver() async {
        do {
            let outcome = try await PlannerRules.shared.rollOverFinishedDays(
                store: store,
                today: CalendarDate.shared.today()
            )
            if let first = outcome.messages.first { message = first }
        } catch {
            message = "Something went wrong closing out the day."
        }
    }

    // MARK: - Blocks

    func toggleCompletion(_ task: TaskBlockEntity) async {
        let completingNow = !task.isCompleted
        let updated = task.doCopy(
            isCompleted: completingNow,
            wasAutoSettled: false,
            actualMinutesSpent: task.actualMinutesSpent == 0 ? task.durationMinutes : task.actualMinutesSpent
        )
        try? await store.upsertTasks(tasks: [updated])

        // Paid once per block, through the ledger, so ticking and unticking is not a seed press.
        let key = SeedEconomy.shared.taskCompleted(taskId: task.id)
        if completingNow {
            _ = try? await store.recordEarningIfNew(
                eventKey: key,
                seeds: SeedEconomy.Payout.shared.TASK_COMPLETED,
                reason: "Finished \(task.title)"
            )
        } else {
            _ = try? await store.forgetEarning(eventKey: key)
        }
    }

    func toggleItem(_ item: BlockItemEntity, done: Bool) async {
        var siblings = blockItems[item.parentTaskId] ?? []
        siblings = siblings.map { $0.id == item.id ? $0.doCopy(isDone: done) : $0 }
        try? await store.replaceItems(taskId: item.parentTaskId, items: siblings)
    }

    func toggleExpanded(_ taskId: Int64) {
        if expandedBlockIds.contains(taskId) {
            expandedBlockIds.remove(taskId)
        } else {
            expandedBlockIds.insert(taskId)
        }
    }

    // MARK: - Quick add

    /// Reads a typed line without committing it, so the interpretation is on screen first.
    func previewQuickAdd(_ text: String) -> QuickAddParser.Parsed {
        QuickAddParser.shared.parse(
            input: text,
            todayDateString: CalendarDate.shared.today(),
            nowMinutes: nowMinutes
        )
    }

    func submitQuickAdd(_ text: String) async {
        let parsed = previewQuickAdd(text)
        guard parsed.isUsable else {
            message = "Give it a name — \"gym 7pm 1h\", say."
            return
        }
        let task = TaskBlockEntity(
            id: 0,
            title: parsed.title,
            dateString: parsed.dateString,
            startTimeMinutes: parsed.startMinutes?.int32Value ?? 540,
            durationMinutes: parsed.durationMinutes?.int32Value ?? 60,
            category: parsed.category ?? "Work",
            hasFixedTime: parsed.startMinutes != nil
        )
        try? await store.upsertTasks(tasks: [task])
    }

    // MARK: - Running late

    func pushDayBack(minutes: Int32) async {
        let hours = WeeklyHours.shared.forDate(
            dateString: today,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let outcome = RunningLate.shared.reflow(
            dayBlocks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            nowMinutes: nowMinutes,
            lateMinutes: minutes,
            dayEndMinutes: hours.end
        )
        if !outcome.moved.isEmpty { try? await store.upsertTasks(tasks: outcome.moved) }
        if !outcome.dropped.isEmpty { try? await store.upsertTasks(tasks: outcome.dropped) }
        message = outcome.describe()
    }

    // MARK: - Fill the gaps

    func fillGaps() async {
        let hours = WeeklyHours.shared.forDate(
            dateString: selectedDate,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let plan = GapFiller.shared.plan(
            dayBlocks: tasksOnSelectedDate,
            backlog: backlog,
            hours: hours,
            dateString: selectedDate,
            notBefore: selectedDate == today ? nowMinutes : -1
        )
        if !plan.placed.isEmpty { try? await store.upsertTasks(tasks: plan.placed) }
        message = plan.describe()
    }
}

// MARK: - Pairing

extension PlannerModel {

    /// Claims a code, so two people can look after one companion.
    ///
    /// The code itself is generated and validated by the shared module, which is what keeps the
    /// two apps able to read each other's: an iOS-only alphabet would produce codes an Android
    /// user could not type.
    func pair(code: String) async throws {
        let normalised = PairingCode.shared.normalise(raw: code)
        guard PairingCode.shared.isValid(raw: normalised) else {
            message = "That code isn't six characters."
            return
        }
        try await store.savePairing(pairing: CompanionPairingEntity(
            id: 0,
            pairingCode: normalised,
            myName: profile?.name ?? "You"
        ))
        message = "Paired. Nothing reaches their phone yet — the transport isn't built."
    }

    func createPairingCode() async throws {
        let code = PairingCode.shared.generate(random: KotlinRandom.Default.shared)
        try await store.savePairing(pairing: CompanionPairingEntity(
            id: 0,
            pairingCode: code,
            myName: profile?.name ?? "You"
        ))
        message = "Your code is \(code). Read it to them."
    }

    func unpair() async throws {
        try await store.clearPairing()
    }
}
