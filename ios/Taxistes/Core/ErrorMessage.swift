import Foundation

extension Localizer {
    /// What to tell the user about a failed call. The server already localises `detail` through
    /// `Accept-Language`, so it wins over a generic message.
    func message(for error: Error) -> String {
        guard let error = error as? APIError else { return t("errors.unexpected") }
        switch error {
        case .offline:
            return t("errors.offline")
        case .http(429, let problem, _):
            return problem?.detail ?? t("errors.rateLimited")
        case .http(let status, let problem, _):
            if let detail = problem?.detail { return detail }
            return t(status >= 500 ? "errors.server" : "errors.unexpected")
        case .invalidResponse:
            return t("errors.unexpected")
        }
    }
}
