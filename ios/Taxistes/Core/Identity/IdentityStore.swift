import Foundation

/// What survives a restart for a signed-in device. The access token is kept in memory only.
nonisolated struct StoredIdentity: Codable, Sendable {
    var userId: UUID
    var deviceId: UUID
    var keyKind: DeviceKey.Kind
    var refreshToken: String
    var refreshTokenExpiresAt: Date
}

/// Persists the device key and the identity in the Keychain.
nonisolated struct IdentityStore: Sendable {
    var keychain = Keychain()

    private static let identityAccount = "identity"
    private static let keyAccount = "deviceKey"

    func load() -> (StoredIdentity, DeviceKey)? {
        guard let json = keychain.data(for: Self.identityAccount),
              let identity = try? JSONCoding.decoder().decode(StoredIdentity.self, from: json),
              let keyData = keychain.data(for: Self.keyAccount),
              let key = try? DeviceKey(kind: identity.keyKind, data: keyData)
        else { return nil }
        return (identity, key)
    }

    func save(_ identity: StoredIdentity, key: DeviceKey) throws {
        try keychain.set(key.dataRepresentation, for: Self.keyAccount)
        try save(identity)
    }

    func save(_ identity: StoredIdentity) throws {
        try keychain.set(try JSONCoding.encoder().encode(identity), for: Self.identityAccount)
    }

    func clear() {
        keychain.remove(Self.identityAccount)
        keychain.remove(Self.keyAccount)
    }
}

/// Random id generated once per install and sent as `X-Install-Id`, so abuse limits apply per device
/// instead of per network. Kept in UserDefaults on purpose: reinstalling the app gives a new one.
nonisolated enum InstallId {
    private static let key = "taxistes.installId"

    static func current(_ defaults: UserDefaults = .standard) -> String {
        if let existing = defaults.string(forKey: key) { return existing }
        let fresh = UUID().uuidString.lowercased()
        defaults.set(fresh, forKey: key)
        return fresh
    }
}
