/**
 * The browser's device identity: an EC P-256 key pair whose private half is a
 * non-extractable WebCrypto key. It never leaves IndexedDB; the server only ever
 * sees the public JWK and signatures (see README, "Accounts").
 */

/** Prefix the server expects before the challenge (`DeviceKeys.SIGNED_PREFIX`). */
export const SIGNED_PREFIX = 'taxistes-auth-v1:';

const ALGORITHM: EcKeyGenParams = { name: 'ECDSA', namedCurve: 'P-256' };

export function generateDeviceKey(): Promise<CryptoKeyPair> {
  // extractable = false applies to the private key; the public key stays exportable.
  return crypto.subtle.generateKey(ALGORITHM, false, ['sign', 'verify']);
}

/** Public part only, as the JSON string `KeyProof.publicKeyJwk` expects. */
export async function publicJwk(key: CryptoKeyPair): Promise<string> {
  const { kty, crv, x, y } = await crypto.subtle.exportKey('jwk', key.publicKey);
  return JSON.stringify({ kty, crv, x, y });
}

/** WebCrypto returns the raw `r||s` form, which the server accepts as is. */
export async function signChallenge(key: CryptoKeyPair, challenge: string): Promise<string> {
  const data = new TextEncoder().encode(SIGNED_PREFIX + challenge);
  const signature = await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key.privateKey, data);
  return base64Url(new Uint8Array(signature));
}

export function base64Url(bytes: Uint8Array): string {
  let binary = '';
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
