import Foundation

/// `GET /rights`: general information on a passenger's rights, in the app language. Not legal advice.
nonisolated struct Rights: Codable, Sendable {
    nonisolated struct Section: Codable, Sendable, Identifiable {
        var id: String
        var title: String
        var paragraphs: [String]
    }

    var locale: String
    var title: String
    var intro: String?
    /// True until a lawyer has validated the text: the screen shows a warning.
    var provisional: Bool?
    /// `yyyy-MM-dd`, kept as text: the shared decoder reads instants only.
    var updatedOn: String?
    var sections: [Section]
}

extension APIClient {
    /// 404 while the text awaits legal review in production.
    func rights() async throws -> Rights {
        try await send(APIRequest(path: "api/v1/rights"))
    }
}

/// The last rights text per language, on disk so the screen still opens offline. A 404 drops the copy, so a
/// withdrawn text is not shown again.
final class RightsStore: Sendable {
    private let api: APIClient
    private let directory: URL

    init(api: APIClient, directory: URL = URL.applicationSupportDirectory.appending(path: "rights")) {
        self.api = api
        self.directory = directory
    }

    func cached(_ language: AppLanguage) -> Rights? {
        guard let data = try? Data(contentsOf: file(language)) else { return nil }
        return try? JSONCoding.decoder().decode(Rights.self, from: data)
    }

    func refresh(_ language: AppLanguage) async throws -> Rights {
        do {
            let rights = try await api.rights()
            try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            if let data = try? JSONEncoder().encode(rights) { try? data.write(to: file(language), options: .atomic) }
            return rights
        } catch let error as APIError where error.status == 404 {
            try? FileManager.default.removeItem(at: file(language))
            throw error
        }
    }

    private func file(_ language: AppLanguage) -> URL {
        directory.appending(path: "\(language.apiCode).json")
    }
}
