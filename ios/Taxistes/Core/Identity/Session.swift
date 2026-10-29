import Foundation
import Observation

/// The optional pseudonymous account of this device. Reporting and browsing never need it.
/// Mirrors the web's `Session`: refresh first, and when that fails prove possession of the device
/// key with a signed challenge; when that fails too the device was revoked and is forgotten.
@Observable
final class Session: AccessTokenProvider {
    private(set) var isSignedIn = false
    private(set) var me: Me?

    @ObservationIgnored private let api: APIClient
    @ObservationIgnored private let store: IdentityStore
    @ObservationIgnored private var identity: StoredIdentity?
    @ObservationIgnored private var key: DeviceKey?
    @ObservationIgnored private var accessToken: (value: String, expiresAt: Date)?
    @ObservationIgnored private var renewal: Task<String?, Error>?

    /// Refresh this long before the access token actually expires.
    private static let expiryMargin: TimeInterval = 30

    init(api: APIClient, store: IdentityStore = IdentityStore()) {
        self.api = api
        self.store = store
        if let (identity, key) = store.load() {
            self.identity = identity
            self.key = key
            isSignedIn = true
        }
        api.tokens = self
    }

    var hasAccount: Bool { identity != nil }
    var deviceId: UUID? { identity?.deviceId }
    var usesSecureEnclave: Bool { key?.kind == .secureEnclave }

    func accessToken(force: Bool) async throws -> String? {
        guard identity != nil else { return nil }
        if !force, let accessToken, accessToken.expiresAt.addingTimeInterval(-Self.expiryMargin) > .now {
            return accessToken.value
        }
        if let renewal { return try await renewal.value }
        let task = Task { try await renew() }
        renewal = task
        defer { renewal = nil }
        return try await task.value
    }

    /// Creates an account for a fresh device key. Returns the recovery code, to show once.
    func register(locale: String) async throws -> String {
        let key = try DeviceKey.generate()
        let session = try await api.register(RegisterRequest(key: try await keyProof(key), platform: .ios, locale: locale))
        try adopt(key, session)
        return session.recoveryCode ?? ""
    }

    /// Moves an existing account to this device (other devices are signed out by the server).
    /// Returns the new recovery code, if one was issued.
    func recover(code: String? = nil, email: String? = nil, emailCode: String? = nil) async throws -> String? {
        let key = try DeviceKey.generate()
        let session = try await api.recover(RecoverRequest(recoveryCode: code, email: email, emailCode: emailCode,
                                                           key: try await keyProof(key), platform: .ios))
        try adopt(key, session)
        return session.recoveryCode
    }

    @discardableResult
    func loadMe() async throws -> Me? {
        guard identity != nil else { return nil }
        do {
            let me = try await api.me()
            self.me = me
            return me
        } catch let error as APIError where error.isAuthError {
            forget()
            return nil
        }
    }

    func update(_ me: Me) {
        self.me = me
    }

    /// Signs this device out for good: its key is revoked on the server and wiped here.
    func signOut() async throws {
        if let deviceId = identity?.deviceId {
            do {
                try await api.revokeDevice(id: deviceId)
            } catch let error as APIError where error.isAuthError {
                // Already revoked elsewhere: just forget it locally.
            }
        }
        forget()
    }

    func erase(withdrawReports: Bool) async throws {
        try await api.eraseAccount(withdrawReports: withdrawReports)
        forget()
    }

    /// Drops the local identity, e.g. after the server answered that this device is revoked.
    func forget() {
        identity = nil
        key = nil
        accessToken = nil
        me = nil
        isSignedIn = false
        store.clear()
    }

    private func renew() async throws -> String? {
        guard let identity, let key else { return nil }
        do {
            return try storeTokens(try await api.refresh(identity.refreshToken))
        } catch let error as APIError where error.isAuthError {
            // Refresh token expired or already rotated: prove possession of the key instead.
        }
        do {
            let challenge = try await api.challenge().challenge
            let tokens = try await api.login(LoginRequest(deviceId: identity.deviceId, challenge: challenge,
                                                          signature: try key.signChallenge(challenge)))
            return try storeTokens(tokens)
        } catch let error as APIError where error.isAuthError {
            forget() // the device was revoked or the account erased
            return nil
        }
    }

    private func keyProof(_ key: DeviceKey) async throws -> KeyProof {
        let challenge = try await api.challenge().challenge
        return KeyProof(publicKeyJwk: key.publicJWK, challenge: challenge, signature: try key.signChallenge(challenge))
    }

    private func adopt(_ key: DeviceKey, _ session: AuthSession) throws {
        let identity = StoredIdentity(userId: session.userId, deviceId: session.deviceId, keyKind: key.kind,
                                      refreshToken: session.refreshToken, refreshTokenExpiresAt: session.refreshTokenExpiresAt)
        try store.save(identity, key: key)
        self.identity = identity
        self.key = key
        accessToken = (session.accessToken, session.accessTokenExpiresAt)
        isSignedIn = true
    }

    private func storeTokens(_ tokens: TokenResponse) throws -> String {
        guard var identity else { return tokens.accessToken }
        identity.refreshToken = tokens.refreshToken
        identity.refreshTokenExpiresAt = tokens.refreshTokenExpiresAt
        try store.save(identity)
        self.identity = identity
        accessToken = (tokens.accessToken, tokens.accessTokenExpiresAt)
        return tokens.accessToken
    }
}
