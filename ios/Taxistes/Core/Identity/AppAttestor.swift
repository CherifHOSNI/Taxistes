import CryptoKit
import DeviceCheck
import Foundation

/// Client half of Apple App Attest on write requests (plan §9.10).
///
/// One App Attest key per install. The first write attests it (`X-App-Attest-Attestation`), every
/// later write sends an assertion (`X-App-Attest`). Both are computed over SHA-256 of the exact body
/// bytes, which on registration include the server's single-use challenge. `X-App-Attest-Key`
/// names the key either way.
///
/// The server does not verify these headers yet (Phase 6), and App Attest is unsupported on the
/// simulator, where no header is sent.
final class AppAttestor: RequestAttestor {
    private let service = DCAppAttestService.shared
    private let defaults: UserDefaults

    private static let keyIdKey = "taxistes.appAttest.keyId"
    private static let attestedKey = "taxistes.appAttest.attested"

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func headers(forBody body: Data) async -> [String: String] {
        guard service.isSupported else { return [:] }
        let clientDataHash = Data(SHA256.hash(data: body))
        do {
            let keyId = try await keyId()
            if defaults.bool(forKey: Self.attestedKey) {
                let assertion = try await service.generateAssertion(keyId, clientDataHash: clientDataHash)
                return ["X-App-Attest-Key": keyId, "X-App-Attest": assertion.base64EncodedString()]
            }
            let attestation = try await service.attestKey(keyId, clientDataHash: clientDataHash)
            defaults.set(true, forKey: Self.attestedKey)
            return ["X-App-Attest-Key": keyId, "X-App-Attest-Attestation": attestation.base64EncodedString()]
        } catch {
            // An invalidated key (e.g. after a device restore) gets replaced on the next write.
            if (error as? DCError)?.code == .invalidKey {
                defaults.removeObject(forKey: Self.keyIdKey)
                defaults.removeObject(forKey: Self.attestedKey)
            }
            return [:]
        }
    }

    private func keyId() async throws -> String {
        if let existing = defaults.string(forKey: Self.keyIdKey) { return existing }
        let keyId = try await service.generateKey()
        defaults.set(keyId, forKey: Self.keyIdKey)
        defaults.set(false, forKey: Self.attestedKey)
        return keyId
    }
}
