import Foundation

/// Deployment settings, read from Info.plist (filled from build settings in project.yml).
/// UI tests can point the app elsewhere through launch environment variables.
nonisolated struct AppConfig: Sendable {
    let apiBaseURL: URL
    let mapStyleURL: URL

    static let current: AppConfig = {
        let env = ProcessInfo.processInfo.environment
        let info = Bundle.main.infoDictionary ?? [:]
        func url(_ envKey: String, _ plistKey: String, _ fallback: String) -> URL {
            let raw = env[envKey] ?? info[plistKey] as? String ?? fallback
            return URL(string: raw) ?? URL(string: fallback)!
        }
        return AppConfig(
            apiBaseURL: url("TAXISTES_API_BASE_URL", "TaxistesAPIBaseURL", "http://localhost:8080"),
            mapStyleURL: url("TAXISTES_MAP_STYLE_URL", "TaxistesMapStyleURL", "https://tiles.openfreemap.org/styles/liberty"))
    }()
}
