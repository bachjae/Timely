import Foundation
import TimelyShared

/// The widget's read-only view of the app's database.
///
/// A widget runs in its own process, so it cannot share the app's store object — it opens the same
/// file. That works only if the file lives somewhere both can reach, which means an app group;
/// the app writes to the group container and the widget reads from it.
///
/// Deliberately read-mostly. The single write is the tick, and it is a narrow one: complete a
/// block if it is still open. Anything more from a home screen would be a way to lose data by
/// accident.
final class WidgetStore {

    static let shared = WidgetStore()

    /// Must match the app group in both targets' entitlements.
    static let appGroup = "group.com.example.timely"

    private let database: SqliteDatabase?

    private init() {
        guard let folder = FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: Self.appGroup) else {
            database = nil
            return
        }
        database = SqliteDatabase(url: folder.appendingPathComponent("timely.sqlite"))
    }

    func tasks(on dateString: String) -> [TaskBlockEntity] {
        database?.readTasks().filter { $0.dateString == dateString } ?? []
    }

    func profile() -> MascotProfileEntity? { database?.readProfile() }

    /// Completes a block, but only if it is still open.
    ///
    /// The guard matters because the tap may be acting on a widget drawn a long time ago: silently
    /// re-completing something, or completing something the user has since deleted, is the kind of
    /// bug that makes people stop trusting the number on the ring.
    func completeIfStillOpen(id: Int64) {
        guard let database,
              let task = database.readTasks().first(where: { $0.id == id }),
              !task.isCompleted else { return }

        database.upsertTasks([
            task.doCopy(
                isCompleted: true,
                wasAutoSettled: false,
                actualMinutesSpent: task.actualMinutesSpent == 0 ? task.durationMinutes : task.actualMinutesSpent
            )
        ])
    }
}
