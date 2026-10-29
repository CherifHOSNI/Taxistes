import CryptoKit
import Foundation

/// The device's account key: ECDSA P-256 (ES256), generated in the Secure Enclave when the
/// hardware has one. The simulator has none and falls back to a software key kept in the Keychain.
nonisolated enum DeviceKey: Sendable {
    case secureEnclave(SecureEnclave.P256.Signing.PrivateKey)
    case software(P256.Signing.PrivateKey)

    enum Kind: String, Codable, Sendable {
        case secureEnclave, software
    }

    /// Prefix the server expects in front of every challenge it hands out (`AccountDtos.ChallengeResponse`).
    static let challengePrefix = "taxistes-auth-v1:"

    static func generate() throws -> DeviceKey {
        if SecureEnclave.isAvailable {
            return .secureEnclave(try SecureEnclave.P256.Signing.PrivateKey())
        }
        return .software(P256.Signing.PrivateKey())
    }

    /// Restores a key from `dataRepresentation`. A Secure Enclave blob is only an encrypted
    /// handle: it is useless on any other device.
    init(kind: Kind, data: Data) throws {
        switch kind {
        case .secureEnclave: self = .secureEnclave(try SecureEnclave.P256.Signing.PrivateKey(dataRepresentation: data))
        case .software: self = .software(try P256.Signing.PrivateKey(rawRepresentation: data))
        }
    }

    var kind: Kind {
        switch self {
        case .secureEnclave: .secureEnclave
        case .software: .software
        }
    }

    var dataRepresentation: Data {
        switch self {
        case .secureEnclave(let key): key.dataRepresentation
        case .software(let key): key.rawRepresentation
        }
    }

    var publicKey: P256.Signing.PublicKey {
        switch self {
        case .secureEnclave(let key): key.publicKey
        case .software(let key): key.publicKey
        }
    }

    /// The public key as a JWK, the format of `KeyProof.publicKeyJwk`.
    var publicJWK: String {
        let point = publicKey.x963Representation // 0x04 || X (32 bytes) || Y (32 bytes)
        let x = point.dropFirst().prefix(32)
        let y = point.dropFirst(33)
        return #"{"crv":"P-256","kty":"EC","x":"\#(Base64URL.encode(x))","y":"\#(Base64URL.encode(y))"}"#
    }

    /// base64url raw `r || s` signature of `taxistes-auth-v1:<challenge>` (SHA-256 is applied by CryptoKit).
    func signChallenge(_ challenge: String) throws -> String {
        let message = Data((Self.challengePrefix + challenge).utf8)
        let signature: P256.Signing.ECDSASignature = switch self {
        case .secureEnclave(let key): try key.signature(for: message)
        case .software(let key): try key.signature(for: message)
        }
        return Base64URL.encode(signature.rawRepresentation)
    }
}

nonisolated enum Base64URL {
    static func encode<D: DataProtocol>(_ data: D) -> String {
        Data(data).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    static func decode(_ string: String) -> Data? {
        var s = string.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        s += String(repeating: "=", count: (4 - s.count % 4) % 4)
        return Data(base64Encoded: s)
    }
}
