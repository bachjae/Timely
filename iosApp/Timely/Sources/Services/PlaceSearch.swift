import Foundation

/// One candidate place, ready to show in a picker.
struct PlaceSuggestion: Identifiable, Hashable {
    let id = UUID()
    let label: String
    let detail: String
    let latitude: Double
    let longitude: Double

    /// The full text stored on a block, so a saved place round-trips to something re-searchable.
    var fullAddress: String { detail.isEmpty ? label : "\(label), \(detail)" }
}

/// A place the user has named — home, work, the gym.
struct SavedPlace: Identifiable, Hashable {
    let id: Int64
    let label: String
    let address: String
    let latitude: Double
    let longitude: Double
}

/// Finding real places for text the user types.
///
/// The same two services Android uses, for the same reasons. **Photon** is built for as-you-type
/// search: it tolerates partial input and returns ranked candidates. **Nominatim** is the fallback
/// — excellent at whole addresses, poor at fragments, and capped at one request a second, which is
/// why it is wrong to call on every keystroke.
///
/// Neither needs a key, an account or a login, which is what keeps the no-auth rule intact.
///
/// The important design point is the picker itself. An earlier version of the Android app geocoded
/// whatever free text was in the field and silently used the first result, so typing "Gym"
/// resolved to *somebody's* gym, anywhere on earth, with nothing on screen to say it had gone
/// wrong. Search returns candidates; the user chooses.
enum PlaceSearch {

    /// Nothing shorter is worth a round trip, and Photon ranks it poorly anyway.
    static let minimumQueryLength = 3

    enum Failure: Equatable {
        case tooShort
        case noMatch
        /// Neither service could be reached. Distinct from `noMatch` on purpose: one is a typo,
        /// the other is nothing the user can fix by retyping, and they look identical on a phone.
        case unreachable

        var message: String {
            switch self {
            case .tooShort: return "Keep typing…"
            case .noMatch: return "No place found by that name. Try a street and town."
            case .unreachable: return "Couldn't reach the map service. Check your connection."
            }
        }
    }

    struct Outcome {
        let suggestions: [PlaceSuggestion]
        let failure: Failure?
    }

    static func search(_ query: String) async -> Outcome {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= minimumQueryLength else { return Outcome(suggestions: [], failure: .tooShort) }

        var transportFailed = false

        do {
            let photon = try await photonSearch(trimmed)
            if !photon.isEmpty { return Outcome(suggestions: photon, failure: nil) }
        } catch {
            transportFailed = true
        }

        do {
            let fallback = try await nominatimSearch(trimmed)
            if !fallback.isEmpty { return Outcome(suggestions: fallback, failure: nil) }
        } catch {
            transportFailed = true
        }

        return Outcome(suggestions: [], failure: transportFailed ? .unreachable : .noMatch)
    }

    // MARK: - Photon

    private static func photonSearch(_ query: String) async throws -> [PlaceSuggestion] {
        var components = URLComponents(string: "https://photon.komoot.io/api/")!
        components.queryItems = [
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "limit", value: "6"),
            URLQueryItem(name: "lang", value: "en")
        ]
        var request = URLRequest(url: components.url!)
        request.setValue("Timely/0.9 (iOS planner)", forHTTPHeaderField: "User-Agent")
        request.timeoutInterval = 10

        let (data, _) = try await URLSession.shared.data(for: request)
        let decoded = try JSONDecoder().decode(PhotonResponse.self, from: data)
        return decoded.features.compactMap(suggestion(from:))
    }

    /// GeoJSON order: longitude first, then latitude. Getting this backwards puts London in Sudan.
    private static func suggestion(from feature: PhotonFeature) -> PlaceSuggestion? {
        guard let coordinates = feature.geometry?.coordinates, coordinates.count >= 2,
              let properties = feature.properties else { return nil }

        // A named place ("Vauxhall Leisure Centre") reads better than its street line; an address
        // with no name falls back to the street it is on.
        let streetLine = [properties.housenumber, properties.street]
            .compactMap { $0?.isEmpty == false ? $0 : nil }
            .joined(separator: " ")

        let label = properties.name?.isEmpty == false ? properties.name!
            : (streetLine.isEmpty ? properties.city : streetLine)
        guard let label, !label.isEmpty else { return nil }

        let detail = [
            streetLine == label ? nil : (streetLine.isEmpty ? nil : streetLine),
            properties.city,
            properties.postcode,
            properties.country
        ]
        .compactMap { $0?.isEmpty == false ? $0 : nil }
        .reduce(into: [String]()) { unique, part in if !unique.contains(part) { unique.append(part) } }
        .joined(separator: ", ")

        return PlaceSuggestion(
            label: label,
            detail: detail,
            latitude: coordinates[1],
            longitude: coordinates[0]
        )
    }

    private struct PhotonResponse: Decodable { let features: [PhotonFeature] }
    private struct PhotonFeature: Decodable {
        let geometry: PhotonGeometry?
        let properties: PhotonProperties?
    }
    private struct PhotonGeometry: Decodable { let coordinates: [Double]? }
    private struct PhotonProperties: Decodable {
        let name: String?
        let street: String?
        let housenumber: String?
        let postcode: String?
        let city: String?
        let country: String?
    }

    // MARK: - Nominatim

    private static func nominatimSearch(_ query: String) async throws -> [PlaceSuggestion] {
        var components = URLComponents(string: "https://nominatim.openstreetmap.org/search")!
        components.queryItems = [
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "format", value: "json"),
            URLQueryItem(name: "limit", value: "1")
        ]
        var request = URLRequest(url: components.url!)
        // Nominatim's usage policy requires an identifying agent. Sending one is the price of a
        // free service and not sending it is how an app gets the whole service blocked.
        request.setValue("Timely/0.9 (iOS planner)", forHTTPHeaderField: "User-Agent")
        request.timeoutInterval = 10

        let (data, _) = try await URLSession.shared.data(for: request)
        let results = try JSONDecoder().decode([NominatimResult].self, from: data)
        return results.compactMap { result in
            guard let latitude = Double(result.lat), let longitude = Double(result.lon) else { return nil }
            let parts = result.display_name.split(separator: ",", maxSplits: 1).map(String.init)
            return PlaceSuggestion(
                label: parts.first ?? result.display_name,
                detail: parts.count > 1 ? parts[1].trimmingCharacters(in: .whitespaces) : "",
                latitude: latitude,
                longitude: longitude
            )
        }
    }

    private struct NominatimResult: Decodable {
        let lat: String
        let lon: String
        let display_name: String
    }
}
