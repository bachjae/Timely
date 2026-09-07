import Foundation
import CoreLocation

/// Whether you are already where you were going.
///
/// The one part of the app that needs a location permission, and it is off unless somebody turns
/// it on. What it buys: a departure alert is silence when you are already standing in the gym, and
/// early when you are across town from where the journey was measured from. Neither is something a
/// clock can know.
///
/// Nothing is stored. A reading decides one notification and is discarded — there is no location
/// history in this app and there is not going to be one.
@MainActor
final class WhereYouAre: NSObject, CLLocationManagerDelegate {

    static let shared = WhereYouAre()

    /// Within this of the destination, you have arrived and do not need telling to leave.
    static let arrivedMetres = 250.0

    /// How much further than expected counts as further than the journey assumed.
    ///
    /// Generous on purpose: a cached fix can be minutes old and a few hundred metres out, and an
    /// alert brought forward on the strength of noise is worse than one that follows the clock.
    static let notablyFurtherMetres = 2_000.0

    private let manager = CLLocationManager()

    override init() {
        super.init()
        manager.delegate = self
        // Coarse is enough for the question being asked and much cheaper. `judge` below refuses to
        // conclude arrival from a fix vaguer than the arrival radius, so asking for less accuracy
        // costs a capability the app already declines to claim.
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    var hasPermission: Bool {
        switch manager.authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse: return true
        default: return false
        }
    }

    func requestPermission() {
        manager.requestWhenInUseAuthorization()
    }

    enum Verdict {
        /// Nothing known, so the clock decides on its own.
        case noOpinion
        /// Already there. The alert is pointless.
        case alreadyThere
        /// Further out than the journey assumed. Worth saying so.
        case furtherThanPlanned
        /// Roughly where the plan expected. The alert stands as written.
        case asExpected
    }

    /// The last fix the system already has. Deliberately passive: no update requested, no radio
    /// turned on. A reminder is not worth a GPS fix and the battery cost of one.
    var lastKnown: CLLocation? { manager.location }

    func judge(
        destinationLatitude: Double?,
        destinationLongitude: Double?,
        expectedMetres: Double?
    ) -> Verdict {
        guard hasPermission,
              let fix = lastKnown,
              let latitude = destinationLatitude,
              let longitude = destinationLongitude else { return .noOpinion }

        let away = fix.distance(from: CLLocation(latitude: latitude, longitude: longitude))

        // A fix vaguer than the arrival radius cannot establish arrival: it would report someone
        // still at home as standing in the gym, and silence the one alert they needed.
        if fix.horizontalAccuracy <= Self.arrivedMetres, away <= Self.arrivedMetres {
            return .alreadyThere
        }
        if let expectedMetres, away > expectedMetres + Self.notablyFurtherMetres {
            return .furtherThanPlanned
        }
        return .asExpected
    }
}
