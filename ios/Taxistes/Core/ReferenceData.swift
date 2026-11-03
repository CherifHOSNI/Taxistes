import Foundation
import Observation

/// Incident types in the current language, reloaded when the language changes. The labels come
/// from the API, so a new type never needs an App Store release.
@Observable
final class ReferenceData {
    private(set) var incidentTypes: [IncidentType] = []
    private(set) var error: APIError?

    @ObservationIgnored private let api: APIClient
    @ObservationIgnored private var loadedLanguage: AppLanguage?
    /// The latest language asked for: an older request that answers last must not overwrite it.
    @ObservationIgnored private var requestedLanguage: AppLanguage?

    init(api: APIClient) {
        self.api = api
    }

    func load(for language: AppLanguage, force: Bool = false) async {
        guard force || loadedLanguage != language || incidentTypes.isEmpty else { return }
        requestedLanguage = language
        do {
            let types = try await api.incidentTypes(language: language)
            guard requestedLanguage == language else { return }
            incidentTypes = types
            loadedLanguage = language
            error = nil
        } catch let error as APIError {
            self.error = error
        } catch {}
    }

    var negativeTypes: [IncidentType] { incidentTypes.filter { !$0.isPositive } }
    var positiveTypes: [IncidentType] { incidentTypes.filter(\.isPositive) }

    func type(_ code: String) -> IncidentType? {
        incidentTypes.first { $0.code == code }
    }

    func label(_ code: String) -> String {
        type(code)?.label ?? code
    }
}
