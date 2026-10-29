import { SIGNED_PREFIX, base64Url, generateDeviceKey, publicJwk, signChallenge } from './device-key';

function fromBase64Url(value: string): Uint8Array<ArrayBuffer> {
  const binary = atob(value.replace(/-/g, '+').replace(/_/g, '/'));
  return Uint8Array.from(binary, (c) => c.charCodeAt(0));
}

describe('device key', () => {
  it('exports only the public part of the key', async () => {
    const key = await generateDeviceKey();
    const jwk = JSON.parse(await publicJwk(key));
    expect(Object.keys(jwk).sort()).toEqual(['crv', 'kty', 'x', 'y']);
    expect(jwk).toMatchObject({ kty: 'EC', crv: 'P-256' });
    expect(key.privateKey.extractable).toBe(false);
  });

  it('signs the prefixed challenge as raw r||s the server can verify', async () => {
    const key = await generateDeviceKey();
    const signature = fromBase64Url(await signChallenge(key, 'abc123'));
    expect(signature.length).toBe(64);
    const ok = await crypto.subtle.verify(
      { name: 'ECDSA', hash: 'SHA-256' },
      key.publicKey,
      signature,
      new TextEncoder().encode(SIGNED_PREFIX + 'abc123'),
    );
    expect(ok).toBe(true);
  });

  it('encodes base64url without padding', () => {
    expect(base64Url(new Uint8Array([251, 255, 0]))).toBe('-_8A');
  });
});
