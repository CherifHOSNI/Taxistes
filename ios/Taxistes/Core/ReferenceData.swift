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

    init(api: APIClient) {
        self.api = api
    }

    func load(for language: AppLanguage, force: Bool = false) async {
        guard force || loadedLanguage != language || incidentTypes.isEmpty else { return }
        do {
            incidentTypes = try await api.incidentTypes()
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
