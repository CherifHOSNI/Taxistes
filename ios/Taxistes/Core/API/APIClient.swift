import Foundation

nonisolated enum APIError: Error, Sendable {
    /// No network, DNS failure, timeout: the request may be retried later as is.
    case offline
    case http(status: Int, problem: Problem?, retryAfter: TimeInterval?)
    case invalidResponse

    var status: Int? {
        if case .http(let status, _, _) = self { status } else { nil }
    }

    var problem: Problem? {
        if case .http(_, let problem, _) = self { problem } else { nil }
    }

    /// The server answered that the caller is not (or no longer) signed in.
    var isAuthError: Bool {
        [401, 403, 404].contains(status ?? 0)
    }
}

/// Supplies bearer tokens; implemented by `Session`.
protocol AccessTokenProvider: AnyObject {
    var hasAccount: Bool { get }
    func accessToken(force: Bool) async throws -> String?
}

/// Adds device attestation headers to write requests; implemented by `AppAttestor`.
protocol RequestAttestor: AnyObject {
    func headers(forBody body: Data) async -> [String: String]
}

nonisolated struct APIRequest: Sendable {
    enum Auth: Sendable {
        /// Never send a token (`/auth/*`, public reads), so a stale one can't break signing in.
        case none
        /// Send a token when signed in (report submission links the report to the account).
        case optional
        /// Account endpoints.
        case required
    }

    var method = "GET"
    var path: String
    var query: [URLQueryItem] = []
    var body: Data?
    var auth = Auth.none
    /// Write endpoints carry an App Attest assertion over the body (plan §9.10).
    var attested = false
    var headers: [String: String] = [:]
    /// Seconds; evidence uploads (a 30 MB video on a slow network) need much longer than JSON calls.
    var timeout: TimeInterval = 30
}

/// The one HTTP entry point. Every call carries the language, the install id and the platform,
/// like the web's interceptor.
final class APIClient {
    let baseURL: URL
    private let urlSession: URLSession
    private let language: () -> String
    private let installId: String
    weak var tokens: AccessTokenProvider?
    weak var attestor: RequestAttestor?

    let encoder = JSONCoding.encoder()
    let decoder = JSONCoding.decoder()

    init(baseURL: URL, urlSession: URLSession = .shared, installId: String, language: @escaping () -> String) {
        self.baseURL = baseURL
        self.urlSession = urlSession
        self.installId = installId
        self.language = language
    }

    func send<T: Decodable>(_ request: APIRequest, as type: T.Type = T.self) async throws -> T {
        let (data, _) = try await data(for: request)
        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw APIError.invalidResponse
        }
    }

    func sendWithoutResult(_ request: APIRequest) async throws {
        _ = try await data(for: request)
    }

    /// Raw response for callers that need headers or a 304 (the gazetteer bundle).
    func data(for request: APIRequest, acceptStatus: Set<Int> = []) async throws -> (Data, HTTPURLResponse) {
        let token = try await token(for: request, force: false)
        do {
            return try await perform(request, token: token, acceptStatus: acceptStatus)
        } catch let error as APIError where error.status == 401 && token != nil {
            // A token that looked valid was refused (server restarted, key rotated): renew once.
            let fresh = try await self.token(for: request, force: true)
            return try await perform(request, token: fresh, acceptStatus: acceptStatus)
        }
    }

    private func token(for request: APIRequest, force: Bool) async throws -> String? {
        switch request.auth {
        case .none: return nil
        case .optional, .required:
            guard let tokens, tokens.hasAccount else { return nil }
            return try await tokens.accessToken(force: force)
        }
    }

    private func perform(_ request: APIRequest, token: String?, acceptStatus: Set<Int>) async throws -> (Data, HTTPURLResponse) {
        var components = URLComponents(url: baseURL.appending(path: request.path), resolvingAgainstBaseURL: false)!
        if !request.query.isEmpty {
            components.queryItems = request.query
        }
        var urlRequest = URLRequest(url: components.url!)
        urlRequest.httpMethod = request.method
        urlRequest.timeoutInterval = request.timeout
        urlRequest.setValue("application/json", forHTTPHeaderField: "Accept")
        urlRequest.setValue(language(), forHTTPHeaderField: "Accept-Language")
        urlRequest.setValue(installId, forHTTPHeaderField: "X-Install-Id")
        urlRequest.setValue(ClientPlatform.ios.rawValue, forHTTPHeaderField: "X-Client-Platform")
        if let token {
            urlRequest.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body = request.body {
            urlRequest.httpBody = body
            urlRequest.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        if request.attested, let attestor {
            for (name, value) in await attestor.headers(forBody: request.body ?? Data()) {
                urlRequest.setValue(value, forHTTPHeaderField: name)
            }
        }
        for (name, value) in request.headers {
            urlRequest.setValue(value, forHTTPHeaderField: name)
        }

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await urlSession.data(for: urlRequest)
        } catch let error as URLError where error.code != .cancelled {
            throw APIError.offline
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidResponse }
        guard (200..<300).contains(http.statusCode) || acceptStatus.contains(http.statusCode) else {
            throw APIError.http(
                status: http.statusCode,
                problem: try? decoder.decode(Problem.self, from: data),
                retryAfter: http.value(forHTTPHeaderField: "Retry-After").flatMap(TimeInterval.init))
        }
        return (data, http)
    }

    func json<T: Encodable>(_ value: T) -> Data {
        // Encoding our own value types can't fail.
        try! encoder.encode(value)
    }
}
