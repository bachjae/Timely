import Foundation
import Combine
import TimelyShared

/// The iOS half of `PlannerStore`.
///
/// Deliberately raw SQLite rather than Core Data or SwiftData. The schema is already defined — by
/// the shared entities, and by a Room database that has a real person's real data in it. Modelling
/// the same tables a second time in a tool that wants to own them is how two ends drift apart, and
/// two ends that have drifted cannot share a pet. This writes the same columns, by the same names,
/// so a row means the same thing on both platforms.
///
/// Threading: every write hops to a serial queue. SQLite is content with that, and it keeps disk
/// off the main thread.
final class SqlitePlannerStore: PlannerStore {

    private let queue = DispatchQueue(label: "com.example.timely.store")
    fileprivate let database: SqliteDatabase
    private let tasksSubject = CurrentValueSubject<[TaskBlockEntity], Never>([])
    private let itemsSubject = CurrentValueSubject<[BlockItemEntity], Never>([])
    private let profileSubject = CurrentValueSubject<MascotProfileEntity?, Never>(nil)
    private let settingsSubject = CurrentValueSubject<AppSettingsEntity?, Never>(nil)
    private let pairingSubject = CurrentValueSubject<CompanionPairingEntity?, Never>(nil)

    init(filename: String = "timely.sqlite") {
        let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        database = SqliteDatabase(url: folder.appendingPathComponent(filename))
        database.migrate()
        reloadAll()
    }

    // MARK: - Reads

    func observeTasks() -> Kotlinx_coroutines_coreFlow { tasksSubject.asKotlinFlow() }
    func observeBlockItems() -> Kotlinx_coroutines_coreFlow { itemsSubject.asKotlinFlow() }
    func observeProfile() -> Kotlinx_coroutines_coreFlow { profileSubject.asKotlinFlow() }
    func observeSettings() -> Kotlinx_coroutines_coreFlow { settingsSubject.asKotlinFlow() }
    func observePairing() -> Kotlinx_coroutines_coreFlow { pairingSubject.asKotlinFlow() }

    func tasksOn(dateString: String) async throws -> [TaskBlockEntity] {
        tasksSubject.value.filter { $0.dateString == dateString }
    }

    func itemsFor(taskId: Int64) async throws -> [BlockItemEntity] {
        itemsSubject.value
            .filter { $0.parentTaskId == taskId }
            .sorted { $0.orderIndex < $1.orderIndex }
    }

    func profile() async throws -> MascotProfileEntity? { profileSubject.value }

    func settings() async throws -> AppSettingsEntity {
        settingsSubject.value ?? AppSettingsEntity(id: 0)
    }

    func ritualFor(dateString: String) async throws -> DailyRitualEntity? {
        try await run { self.database.readRitual(dateString) }
    }

    // MARK: - Writes

    func upsertTasks(tasks: [TaskBlockEntity]) async throws {
        try await run { self.database.upsertTasks(tasks) }
        reloadTasks()
    }

    func deleteTask(id: Int64) async throws {
        try await run {
            // Items belong to their block and nothing else, so they go with it. There is no
            // foreign key here, which means an orphan would simply never be read again.
            self.database.deleteItems(forTask: id)
            self.database.deleteTask(id)
        }
        reloadTasks()
        reloadItems()
    }

    func replaceItems(taskId: Int64, items: [BlockItemEntity]) async throws {
        try await run { self.database.replaceItems(taskId: taskId, items: items) }
        reloadItems()
    }

    func saveProfile(profile: MascotProfileEntity) async throws {
        try await run { self.database.saveProfile(profile) }
        await MainActor.run { self.profileSubject.send(profile) }
    }

    func saveSettings(settings: AppSettingsEntity) async throws {
        try await run { self.database.saveSettings(settings) }
        await MainActor.run { self.settingsSubject.send(settings) }
    }

    func saveRitual(ritual: DailyRitualEntity) async throws {
        try await run { self.database.saveRitual(ritual) }
    }

    func savePairing(pairing: CompanionPairingEntity) async throws {
        try await run { self.database.savePairing(pairing) }
        await MainActor.run { self.pairingSubject.send(pairing) }
    }

    func clearPairing() async throws {
        try await run { self.database.clearPairing() }
        await MainActor.run { self.pairingSubject.send(nil) }
    }

    // MARK: - What the pair own together

    /// The transport, or the honest stub when this build has no keys.
    ///
    /// `CompanionTransport` decides which, from the same configuration the Android app reads. With
    /// no keys the device-only implementation fails every method that needs another phone rather
    /// than returning an empty success — a shared streak nobody else can see would be worse than
    /// none at all.
    private var companionSync: CompanionSync {
        CompanionTransport.shared.forConfig(
            projectUrl: Secrets.supabaseUrl,
            anonKey: Secrets.supabaseAnonKey,
            seatId: Seat.id,
            store: LocalCompanionStore(database: database)
        )
    }

    func sendCompanionAction(action: CompanionAction) async throws {
        guard let pairing = database.readPairing(), !pairing.pairingCode.isEmpty else {
            throw CompanionError.notPaired
        }
        let result = try await companionSync.send(
            code: pairing.pairingCode,
            action: action,
            fromName: pairing.myName
        )
        _ = result
    }

    /// Adds to the jar, in one statement on the far side.
    ///
    /// The total that comes back is the server's, not this phone's arithmetic: two people can
    /// contribute in the same second, and a read-add-write loses one of them — silently, in the
    /// direction that makes someone feel their seeds evaporated.
    func contributeToJar(seeds: Int32) async throws -> Int32 {
        guard let pairing = database.readPairing(), !pairing.pairingCode.isEmpty else {
            throw CompanionError.notPaired
        }
        let total = try await companionSync.addToJar(code: pairing.pairingCode, seeds: seeds)
        let updated = pairing.doCopy(
            jarSeeds: total.int32Value,
            myJarContribution: pairing.myJarContribution + seeds
        )
        try await savePairing(pairing: updated)
        return total.int32Value
    }

    /// Answers an offer. Accepting is the only path by which it becomes a real block, and the
    /// block is created here, on this device, from something this person tapped.
    func decideHandoff(id: String, accepted: Bool) async throws {
        guard let pairing = database.readPairing(), !pairing.pairingCode.isEmpty else {
            throw CompanionError.notPaired
        }
        try await companionSync.decideHandoff(code: pairing.pairingCode, id: id, accepted: accepted)
        try await run { self.database.setHandoffState(id: id, state: accepted ? "ACCEPTED" : "DECLINED") }

        guard accepted, let offer = database.readOpenHandoffs().first(where: { $0.id == id }) else { return }
        try await saveTask(task: TaskBlockEntity(
            title: offer.title,
            dateString: offer.dateString.isEmpty ? CalendarDate.shared.today() : offer.dateString,
            startTimeMinutes: 540,
            durationMinutes: max(offer.durationMinutes, 15),
            // No time was agreed, so the scheduler finds one rather than the app inventing an hour
            // on someone else's behalf.
            hasFixedTime: false
        ))
    }

    enum CompanionError: Error { case notPaired }

    /// Pays for an event exactly once.
    ///
    /// The insert ignores a conflict on the event key and reports whether it was the one that
    /// landed. Read-then-write would leave a gap in which two quick taps both see "not paid yet"
    /// and both pay — which is precisely the bug the Android ledger exists to prevent.
    func recordEarningIfNew(eventKey: String, seeds: Int32, reason: String) async throws -> Bool {
        let inserted = try await run { self.database.insertLedgerIfNew(eventKey, seeds, reason) }
        guard inserted else { return false }
        if let current = profileSubject.value {
            try await saveProfile(profile: GamificationEngine.shared.grantSeeds(profile: current, count: seeds))
        }
        return true
    }

    func forgetEarning(eventKey: String) async throws -> Int32 {
        let reclaimed = try await run { self.database.deleteLedger(eventKey) }
        guard reclaimed > 0, let current = profileSubject.value else { return 0 }
        // Spent seeds cannot be un-spent, so the balance floors at zero rather than going
        // negative: undoing a task after buying a hat costs the hat nothing.
        try await saveProfile(profile: current.doCopy(
            seedsAvailable: max(0, current.seedsAvailable - reclaimed),
            totalSeedsHarvested: max(0, current.totalSeedsHarvested - reclaimed)
        ))
        return reclaimed
    }

    // MARK: - Plumbing

    private func reloadAll() {
        reloadTasks()
        reloadItems()
        profileSubject.send(database.readProfile())
        settingsSubject.send(database.readSettings())
        pairingSubject.send(database.readPairing())
    }

    private func reloadTasks() {
        queue.async { [weak self] in
            guard let self else { return }
            let rows = self.database.readTasks()
            DispatchQueue.main.async { self.tasksSubject.send(rows) }
        }
    }

    private func reloadItems() {
        queue.async { [weak self] in
            guard let self else { return }
            let rows = self.database.readItems()
            DispatchQueue.main.async { self.itemsSubject.send(rows) }
        }
    }

    private func run<T>(_ work: @escaping () -> T) async throws -> T {
        try await withCheckedThrowingContinuation { continuation in
            queue.async { continuation.resume(returning: work()) }
        }
    }
}

// MARK: - The tables the shared interface does not describe
//
// Wagers, badges, templates and saved places are the app's, not the rules'. `PlannerStore`
// describes what the shared module needs in order to run anywhere; widening it to cover these
// would force Android to reimplement an interface over storage it already has, for no gain.

extension SqlitePlannerStore {
    func wager(on dateString: String) -> DayWagerEntity? { database.readWager(dateString) }
    func saveWager(_ wager: DayWagerEntity) { database.saveWager(wager) }
    func unsettledWagers(before dateString: String) -> [DayWagerEntity] {
        database.unsettledWagersBefore(dateString)
    }

    func badgeIds() -> Set<String> { database.earnedBadgeIds() }
    func awardBadge(_ id: String, on date: String) { database.awardBadge(id, on: date) }

    func templates() -> [DayTemplateEntity] { database.readTemplates() }
    func templateBlocks(_ id: Int64) -> [DayTemplateBlockEntity] { database.readTemplateBlocks(id) }
    func saveTemplate(_ template: DayTemplateEntity, blocks: [DayTemplateBlockEntity]) {
        database.saveTemplate(template, blocks: blocks)
    }
    func markTemplateUsed(_ id: Int64) { database.markTemplateUsed(id) }
    func deleteTemplate(_ id: Int64) { database.deleteTemplate(id) }

    func savedPlaces() -> [SavedPlace] { database.readSavedPlaces() }
    func savePlace(_ place: SavedPlace) { database.savePlace(place) }
    func deletePlace(_ id: Int64) { database.deletePlace(id) }
}
