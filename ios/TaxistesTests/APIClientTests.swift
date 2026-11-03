import Foundation
import Testing
@testable import Taxistes

/// Answers requests from a handler, so the client is tested at the HTTP boundary.
nonisolated final class StubProtocol: URLProtocol, @unchecked Sendable {
    nonisolated(unsafe) static var handler: ((URLRequest) throws -> (Int, [String: String], Data))?
    nonisolated(unsafe) static var requests: [URLRequest] = []

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        var request = request
        if request.httpBody == nil, let stream = request.httpBodyStream {
            request.httpBody = Data(reading: stream)
        }
        Self.requests.append(request)
        do {
            let (status, headers, body) = try Self.handler!(request)
            let response = HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: body)
            client?.urlProtocolDidFinishLoading(self)
        } catch {
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}

    static func session() -> URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [StubProtocol.self]
        return URLSession(configuration: configuration)
    }
}

nonisolated private extension Data {
    init(reading stream: InputStream) {
        self.init()
        stream.open()
        defer { stream.close() }
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let read = stream.read(&buffer, maxLength: buffer.count)
            guard read > 0 else { break }
            append(buffer, count: read)
        }
    }
}

private final class FakeTokens: AccessTokenProvider {
    var hasAccount = true
    var forced = 0
    func accessToken(force: Bool) async throws -> String? {
        if force { forced += 1 }
        return force ? "fresh" : "stale"
    }
}

@Suite(.serialized)
struct APIClientTests {
    let client = APIClient(baseURL: URL(string: "https://api.test")!, urlSession: StubProtocol.session(), installId: "install-1") { "ar-TN" }

    init() {
        StubProtocol.requests = []
    }

    @Test func evidenceGoesUpAsRawBytesWithItsTokenAndNoAccountToken() async throws {
        client.tokens = FakeTokens()
        StubProtocol.handler = { _ in (201, [:], Data("{}".utf8)) }
        let report = UUID()
        try await client.uploadEvidence(reportId: report, grant: EvidenceUploadGrant(token: "tok-1"), data: Data([1, 2, 3]),
                                        mediaType: "image/jpeg")
        let request = try #require(StubProtocol.requests.last)
        #expect(request.url?.path == "/api/v1/reports/\(report.uuidString.lowercased())/evidence")
        #expect(request.value(forHTTPHeaderField: "X-Evidence-Token") == "tok-1")
        #expect(request.value(forHTTPHeaderField: "Content-Type") == "image/jpeg")
        #expect(request.value(forHTTPHeaderField: "Authorization") == nil)
        #expect(request.httpBody == Data([1, 2, 3]))
    }

    @Test func incidentTypesCanAskForAGivenLanguage() async throws {
        StubProtocol.handler = { _ in (200, [:], Data("[]".utf8)) }
        _ = try await client.incidentTypes(language: .fr)
        let request = try #require(StubProtocol.requests.last)
        #expect(request.value(forHTTPHeaderField: "Accept-Language") == "fr")
    }

    @Test func sendsTheCommonHeadersAndNoTokenOnPublicReads() async throws {
        let tokens = FakeTokens()
        client.tokens = tokens
        StubProtocol.handler = { _ in (200, [:], Data("[]".utf8)) }
        _ = try await client.incidentTypes()
        let request = try #require(StubProtocol.requests.last)
        #expect(request.url?.absoluteString == "https://api.test/api/v1/incident-types?polarity=ALL&vehicleKind=ALL")
        #expect(request.value(forHTTPHeaderField: "Accept-Language") == "ar-TN")
        #expect(request.value(forHTTPHeaderField: "X-Install-Id") == "install-1")
        #expect(request.value(forHTTPHeaderField: "X-Client-Platform") == "IOS")
        #expect(request.value(forHTTPHeaderField: "Authorization") == nil)
    }

    @Test func retriesOnceWithAFreshTokenAfterA401() async throws {
        let tokens = FakeTokens()
        client.tokens = tokens
        StubProtocol.handler = { request in
            request.value(forHTTPHeaderField: "Authorization") == "Bearer fresh"
                ? (200, [:], Data(#"{"devices":[]}"#.utf8))
                : (401, [:], Data())
        }
        _ = try await client.devices()
        #expect(tokens.forced == 1)
        #expect(StubProtocol.requests.map { $0.value(forHTTPHeaderField: "Authorization") } == ["Bearer stale", "Bearer fresh"])
    }

    @Test func mapsProblemDetailsAndRetryAfter() async throws {
        StubProtocol.handler = { _ in
            (429, ["Retry-After": "3600", "Content-Type": "application/problem+json"],
             Data(#"{"status":429,"detail":"Trop de signalements","code":"ratelimit.exceeded"}"#.utf8))
        }
        do {
            _ = try await client.createReport(CreateReportRequest(incidentType: "SMOKING"))
            Issue.record("expected an error")
        } catch let APIError.http(status, problem, retryAfter) {
            #expect(status == 429)
            #expect(problem?.code == "ratelimit.exceeded")
            #expect(retryAfter == 3600)
        }
    }

    @Test func reportsAreEncodedWithTheirLocation() async throws {
        StubProtocol.handler = { _ in
            (201, [:], Data(#"{"id":"0b7c4f9e-1d1e-4a5a-9d55-111111111111","status":"PUBLISHED","locationMode":"AREA","area":{"code":"TN-12-51","name":"Ariana Médina","level":"DELEGATION"},"createdAt":"2026-10-29T10:00:00.123456Z"}"#.utf8))
        }
        let created = try await client.createReport(CreateReportRequest(incidentType: "SMOKING",
            location: ReportLocation(mode: .area, areaCode: "TN-12-51")))
        #expect(created.area?.level == .delegation)
        let body = try #require(StubProtocol.requests.last?.httpBody)
        let json = try JSONSerialization.jsonObject(with: body) as! [String: Any]
        #expect((json["location"] as? [String: String]) == ["mode": "AREA", "areaCode": "TN-12-51"])
    }

    @Test func bundleReturnsNilWhenUnchanged() async throws {
        StubProtocol.handler = { request in
            request.value(forHTTPHeaderField: "If-None-Match") == "\"v1\"" ? (304, [:], Data()) : (200, ["ETag": "\"v1\""], Data("{}".utf8))
        }
        let first = try await client.areaBundle(etag: nil)
        #expect(first?.etag == "\"v1\"")
        #expect(try await client.areaBundle(etag: "\"v1\"") == nil)
    }

    @Test func connectivityFailuresAreOffline() async throws {
        StubProtocol.handler = { _ in throw URLError(.notConnectedToInternet) }
        await #expect(throws: APIError.self) { try await client.incidentTypes() }
        do { _ = try await client.incidentTypes() } catch APIError.offline {} catch { Issue.record("got \(error)") }
    }
}
