import Foundation

/// Deployment settings, read from Info.plist (filled from build settings in project.yml).
/// UI tests can point the app elsewhere through launch environment variables.
nonisolated struct AppConfig: Sendable {
    let apiBaseURL: URL
    /// MapLibre style; `{lang}` becomes `fr`, `ar` or `en` (the self-hosted styles of infra/tiles, one per language).
    let mapStyleTemplate: String

    static let fallbackMapStyle = "https://tiles.openfreemap.org/styles/liberty"

    func mapStyleURL(for language: AppLanguage) -> URL {
        URL(string: mapStyleTemplate.replacingOccurrences(of: "{lang}", with: language.rawValue))
            ?? URL(string: Self.fallbackMapStyle)!
    }

    static let current: AppConfig = {
        let env = ProcessInfo.processInfo.environment
        let info = Bundle.main.infoDictionary ?? [:]
        func url(_ envKey: String, _ plistKey: String, _ fallback: String) -> URL {
            let raw = env[envKey] ?? info[plistKey] as? String ?? fallback
            return URL(string: raw) ?? URL(string: fallback)!
        }
        return AppConfig(
            apiBaseURL: url("TAXISTES_API_BASE_URL", "TaxistesAPIBaseURL", "http://localhost:8080"),
            mapStyleTemplate: env["TAXISTES_MAP_STYLE_URL"] ?? info["TaxistesMapStyleURL"] as? String ?? fallbackMapStyle)
    }()
}
