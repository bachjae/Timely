import Foundation
import TimelyShared

/// Where the shared-companion configuration comes from.
///
/// The same two values the Android build reads, and the same rule about which key: this is the
/// **publishable** key, the one meant to ship inside a client. Row-level security is what actually
/// guards the data. The secret key would bypass it entirely and could be unzipped out of any build,
/// so it must never appear here.
///
/// Absent — on a fork, or before the values are set — the app behaves exactly as it did before any
/// of this existed: the device-only stub, which says plainly that nothing reaches another phone.
enum Secrets {

    static var supabaseUrl: String? {
        value(for: "SUPABASE_URL")
    }

    static var supabaseAnonKey: String? {
        value(for: "SUPABASE_ANON_KEY")
    }

    private static func value(for key: String) -> String? {
        guard let raw = Bundle.main.object(forInfoDictionaryKey: key) as? String,
              !raw.trimmingCharacters(in: .whitespaces).isEmpty
        else { return nil }
        return raw
    }
}

/// This device's seat in a pairing: a random UUID, generated once and kept.
///
/// It is not an account and identifies nothing anywhere else. It exists so the far side can tell
/// one half of a pair from the other without either person having signed up for anything.
enum Seat {

    private static let key = "timely.companion.seat"

    static var id: String {
        if let existing = UserDefaults.standard.string(forKey: key) { return existing }
        let fresh = UUID().uuidString
        UserDefaults.standard.set(fresh, forKey: key)
        return fresh
    }
}

/// The device-only companion store, over the same SQLite the rest of the app uses.
///
/// Used when no transport is configured. It keeps the snapshot that a real transport would send,
/// so the moment one exists there is already a day to publish.
final class LocalCompanionStore: CompanionStore {

    private let database: SqliteDatabase

    init(database: SqliteDatabase) {
        self.database = database
    }

    func saveMySummary(code: String, summary: DaySummary) async throws {
        guard let pairing = database.readPairing() else { return }
        database.savePairing(pairing.doCopy(
            myDateString: summary.dateString,
            myCompleted: summary.completedCount,
            myTotal: summary.totalCount,
            myOverdue: summary.overdueCount,
            myProgress: summary.progressPercent,
            myUpdatedAtMillis: summary.updatedAtMillis,
            myStreakDays: summary.streakDays
        ))
    }

    /// Nothing, honestly.
    ///
    /// There is no second phone on a device-only build, and returning this device's own day as
    /// though it were somebody else's would be a lie the rest of the app would then act on.
    func readPartnerSummary(code: String) async throws -> DaySummary? { nil }

    func savePairing(code: String, myName: String) async throws {
        let existing = database.readPairing()
        database.savePairing(
            existing?.doCopy(pairingCode: code, myName: myName)
                ?? CompanionPairingEntity(pairingCode: code, myName: myName)
        )
    }

    func readPartnerName(code: String) async throws -> String? {
        database.readPairing()?.partnerName
    }

    func clearPairing(code: String) async throws {
        database.clearPairing()
    }
}
