import Foundation

/// A measured journey between two points.
struct RoutedJourney {
    let minutes: Int32
    let kilometres: Double
    /// False when the router could not be reached and this is a straight-line fallback.
    let isMeasured: Bool
}

/// Road distance and time, from OSRM.
///
/// Keyless and free, like everything else the app calls. The important property is honesty about
/// which answer you got: a routed journey and a crow-flies guess are very different claims, and an
/// earlier version of the Android app presented the guess as a measurement — which is how a block
/// ended up with a 600-mile commute nobody questioned.
enum Routing {

    /// Beyond these, something has gone wrong with the addresses rather than the journey.
    static let implausibleMinutes: Int32 = 180
    static let implausibleKilometres = 200.0

    static func journey(
        fromLat: Double, fromLon: Double,
        toLat: Double, toLon: Double,
        mode: String
    ) async -> RoutedJourney {
        let profile: String
        switch mode {
        case "WALKING": profile = "foot"
        case "CYCLING": profile = "bike"
        default: profile = "driving"
        }

        let url = URL(string: "https://router.project-osrm.org/route/v1/\(profile)/"
            + "\(fromLon),\(fromLat);\(toLon),\(toLat)?overview=false")!
        var request = URLRequest(url: url)
        request.timeoutInterval = 10

        if let (data, _) = try? await URLSession.shared.data(for: request),
           let decoded = try? JSONDecoder().decode(OsrmResponse.self, from: data),
           let route = decoded.routes.first {
            return RoutedJourney(
                minutes: Int32(max(1, (route.duration / 60).rounded())),
                kilometres: route.distance / 1000,
                isMeasured: true
            )
        }

        // Straight line, clearly flagged. Used so a block is not left with nothing at all, and
        // never presented as a measurement.
        let km = haversineKilometres(fromLat, fromLon, toLat, toLon)
        let assumedSpeed = profile == "foot" ? 5.0 : (profile == "bike" ? 15.0 : 40.0)
        return RoutedJourney(
            minutes: Int32(max(1, (km / assumedSpeed * 60).rounded())),
            kilometres: km,
            isMeasured: false
        )
    }

    static func looksWrong(_ journey: RoutedJourney) -> Bool {
        journey.minutes > implausibleMinutes || journey.kilometres > implausibleKilometres
    }

    static func haversineKilometres(_ lat1: Double, _ lon1: Double, _ lat2: Double, _ lon2: Double) -> Double {
        let radius = 6371.0
        let dLat = (lat2 - lat1) * .pi / 180
        let dLon = (lon2 - lon1) * .pi / 180
        let a = sin(dLat / 2) * sin(dLat / 2)
            + cos(lat1 * .pi / 180) * cos(lat2 * .pi / 180) * sin(dLon / 2) * sin(dLon / 2)
        return radius * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    private struct OsrmResponse: Decodable {
        struct Route: Decodable {
            let duration: Double
            let distance: Double
        }
        let routes: [Route]
    }
}
