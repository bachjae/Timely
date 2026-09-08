import Foundation
import EventKit
import TimelyShared

/// One calendar the phone already syncs.
struct DeviceCalendarSummary: Identifiable, Hashable {
    let id: String
    let title: String
    let source: String
    let colour: String
}

/// Reading the calendars the phone already has, through EventKit.
///
/// The same bargain as Android's CalendarProvider reader: whatever the person already syncs —
/// iCloud, Google, Exchange — is already on the device, so Timely can import it without an
/// account, a login, or a secret .ics link. Read-only, deliberately; Timely has never written to
/// anyone's calendar and asking for permission to would be asking for something it does not need.
@MainActor
final class DeviceCalendar {

    private let store = EKEventStore()

    func requestAccess() async -> Bool {
        if #available(iOS 17.0, *) {
            return (try? await store.requestFullAccessToEvents()) ?? false
        }
        return await withCheckedContinuation { continuation in
            store.requestAccess(to: .event) { granted, _ in continuation.resume(returning: granted) }
        }
    }

    var hasAccess: Bool {
        if #available(iOS 17.0, *) {
            return EKEventStore.authorizationStatus(for: .event) == .fullAccess
        }
        return EKEventStore.authorizationStatus(for: .event) == .authorized
    }

    func calendars() -> [DeviceCalendarSummary] {
        store.calendars(for: .event).map {
            DeviceCalendarSummary(
                id: $0.calendarIdentifier,
                title: $0.title,
                source: $0.source?.title ?? "",
                colour: $0.cgColor.map { colour in "\(colour)" } ?? ""
            )
        }
    }

    /// Events from the chosen calendars, as blocks.
    ///
    /// A window of a week back and a month forward, matching Android. Back as well as forward
    /// because the weekly review and the streak both read days that have already happened, and a
    /// day missing its meetings reports as a day nobody planned.
    func importEvents(
        calendarIds: Set<String>,
        subscriptionId: Int64,
        existing: [TaskBlockEntity],
        privacyMasking: Bool
    ) -> [TaskBlockEntity] {
        guard hasAccess else { return [] }

        let calendars = store.calendars(for: .event).filter { calendarIds.contains($0.calendarIdentifier) }
        guard !calendars.isEmpty else { return [] }

        let from = Calendar.current.date(byAdding: .day, value: -7, to: Date())!
        let to = Calendar.current.date(byAdding: .day, value: 30, to: Date())!
        let events = store.events(matching: store.predicateForEvents(
            withStart: from, end: to, calendars: calendars
        ))

        // A location the user set on one occurrence carries to the rest of the series, so an
        // address is typed once rather than every week.
        let knownLocations = Dictionary(
            existing.filter { !$0.location.isEmpty }.compactMap { task -> (String, TaskBlockEntity)? in
                guard let key = ActivityMatcher.shared.seriesKeyOf(
                    externalUid: task.externalUid, title: task.title
                ) else { return nil }
                return (key, task)
            },
            uniquingKeysWith: { first, _ in first }
        )

        return events.compactMap { event -> TaskBlockEntity? in
            guard let start = event.startDate, let end = event.endDate else { return nil }
            // All-day events have no hour to place and would otherwise fill the grid.
            if event.isAllDay { return nil }

            let startMinutes = Int32(Calendar.current.component(.hour, from: start) * 60
                + Calendar.current.component(.minute, from: start))
            let duration = Int32(max(5, end.timeIntervalSince(start) / 60))
            let title = event.title ?? "Busy"

            let uid = event.eventIdentifier ?? "\(title)-\(start.timeIntervalSince1970)"
            let seriesKey = ActivityMatcher.shared.seriesKeyOf(externalUid: uid, title: title)
            let inherited = seriesKey.flatMap { knownLocations[$0] }

            return TaskBlockEntity(
                id: 0,
                title: privacyMasking ? "Busy" : title,
                dateString: isoDate(start),
                startTimeMinutes: startMinutes,
                durationMinutes: duration,
                // Inferred rather than defaulted to "Work": a gym session imported as work looks
                // like work to the scheduler, the day-off filter and the analytics alike.
                category: ActivityMatcher.shared.inferCategory(title: title) ?? "Work",
                calendarSource: "DEVICE",
                externalUid: uid,
                calendarSubscriptionId: subscriptionId,
                // A blank location from a feed never overwrites one the user typed.
                location: event.location?.isEmpty == false
                    ? (event.location ?? "")
                    : (inherited?.location ?? ""),
                isMeeting: !(event.attendees ?? []).isEmpty,
                latitude: inherited?.latitude,
                longitude: inherited?.longitude
            )
        }
    }

    private func isoDate(_ date: Date) -> String {
        let components = Calendar.current.dateComponents([.year, .month, .day], from: date)
        return String(
            format: "%04d-%02d-%02d",
            components.year ?? 2026, components.month ?? 1, components.day ?? 1
        )
    }
}
