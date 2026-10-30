import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import { AuthSession, KeyProof, MeResponse } from '../api/api';
import { AccountApi } from './account-api';
import { generateDeviceKey, publicJwk, signChallenge } from './device-key';
import { IdentityStore, StoredIdentity } from './identity-store';

type State = 'loading' | 'signedOut' | 'signedIn';

/** Refresh this long before the access token actually expires. */
const EXPIRY_MARGIN_MS = 30_000;

/**
 * The optional pseudonymous account of this browser. Reporting and browsing never need it.
 * The private key and the refresh token live in IndexedDB; the access token only in memory.
 */
@Injectable({ providedIn: 'root' })
export class Session {
  private readonly api = inject(AccountApi);
  private readonly store = inject(IdentityStore);

  private identity?: StoredIdentity;
  private accessToken?: { value: string; expiresAt: number };
  private pending?: Promise<string | null>;

  private readonly state = signal<State>('loading');
  readonly me = signal<MeResponse | null>(null);
  readonly signedIn = computed(() => this.state() === 'signedIn');
  readonly ready = computed(() => this.state() !== 'loading');

  get deviceId(): string | undefined {
    return this.identity?.deviceId;
  }

  async init(): Promise<void> {
    this.identity = await this.store.load();
    this.state.set(this.identity ? 'signedIn' : 'signedOut');
  }

  /**
   * A valid access token, refreshed or re-obtained by signing a challenge when needed.
   * Resolves to null when there is no account or the device was signed out remotely.
   */
  token(force = false): Promise<string | null> {
    if (!this.identity) return Promise.resolve(null);
    if (!force && this.accessToken && this.accessToken.expiresAt - EXPIRY_MARGIN_MS > Date.now()) {
      return Promise.resolve(this.accessToken.value);
    }
    this.pending ??= this.renew().finally(() => (this.pending = undefined));
    return this.pending;
  }

  /** Creates an account for a fresh device key. Returns the recovery code, to show once. */
  async register(locale: string, captcha?: string | null): Promise<string> {
    const key = await generateDeviceKey();
    const session = await firstValueFrom(this.api.register(await this.keyProof(key), locale, captcha));
    await this.adopt(key, session);
    return session.recoveryCode ?? '';
  }

  /** Moves an existing account to this browser. Returns the new recovery code, if one was issued. */
  async recover(proof: { recoveryCode: string } | { email: string; emailCode: string }): Promise<string | null> {
    const key = await generateDeviceKey();
    const session = await firstValueFrom(this.api.recover({ ...proof, key: await this.keyProof(key) }));
    await this.adopt(key, session);
    return session.recoveryCode ?? null;
  }

  async loadMe(): Promise<MeResponse | null> {
    if (!this.identity) return null;
    const me = await firstValueFrom(this.api.me());
    this.me.set(me);
    return me;
  }

  /** Signs this browser out for good: its key is revoked on the server and wiped here. */
  async signOut(): Promise<void> {
    const deviceId = this.identity?.deviceId;
    try {
      if (deviceId) await firstValueFrom(this.api.revokeDevice(deviceId));
    } catch (e) {
      if (!isAuthError(e)) throw e; // already revoked elsewhere: just forget it locally
    }
    await this.forget();
  }

  async erase(withdrawReports: boolean): Promise<void> {
    await firstValueFrom(this.api.erase(withdrawReports));
    await this.forget();
  }

  /** Drops the local identity, e.g. after the server answered that this device is revoked. */
  async forget(): Promise<void> {
    this.identity = undefined;
    this.accessToken = undefined;
    this.me.set(null);
    this.state.set('signedOut');
    await this.store.clear();
  }

  private async renew(): Promise<string | null> {
    // Another tab may have rotated the refresh token already; re-using the old one would sign us out.
    const identity = (await this.store.load()) ?? this.identity!;
    this.identity = identity;
    try {
      const tokens = await firstValueFrom(this.api.refresh(identity.refreshToken));
      return await this.storeTokens(tokens.accessToken!, tokens.accessTokenExpiresAt!, tokens.refreshToken!, tokens.refreshTokenExpiresAt!);
    } catch (e) {
      if (!isAuthError(e)) throw e;
    }
    // Refresh token expired or rotated by a parallel tab: prove possession of the key instead.
    try {
      const { challenge } = await firstValueFrom(this.api.challenge());
      const signature = await signChallenge(identity.key, challenge!);
      const tokens = await firstValueFrom(this.api.login(identity.deviceId, challenge!, signature));
      return await this.storeTokens(tokens.accessToken!, tokens.accessTokenExpiresAt!, tokens.refreshToken!, tokens.refreshTokenExpiresAt!);
    } catch (e) {
      if (!isAuthError(e)) throw e;
      await this.forget(); // the device was revoked or the account erased
      return null;
    }
  }

  private async keyProof(key: CryptoKeyPair): Promise<KeyProof> {
    const { challenge } = await firstValueFrom(this.api.challenge());
    return { publicKeyJwk: await publicJwk(key), challenge: challenge!, signature: await signChallenge(key, challenge!) };
  }

  private async adopt(key: CryptoKeyPair, session: AuthSession): Promise<void> {
    this.identity = {
      key,
      userId: session.userId!,
      deviceId: session.deviceId!,
      refreshToken: session.refreshToken!,
      refreshTokenExpiresAt: session.refreshTokenExpiresAt!,
    };
    await this.storeTokens(session.accessToken!, session.accessTokenExpiresAt!, session.refreshToken!, session.refreshTokenExpiresAt!);
    this.state.set('signedIn');
  }

  private async storeTokens(access: string, accessExpiresAt: string, refresh: string, refreshExpiresAt: string): Promise<string> {
    this.accessToken = { value: access, expiresAt: Date.parse(accessExpiresAt) };
    this.identity = { ...this.identity!, refreshToken: refresh, refreshTokenExpiresAt: refreshExpiresAt };
    await this.store.save(this.identity);
    return access;
  }
}

function isAuthError(e: unknown): boolean {
  return e instanceof HttpErrorResponse && (e.status === 401 || e.status === 403 || e.status === 404);
}
