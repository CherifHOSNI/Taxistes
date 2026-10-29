import { Injectable } from '@angular/core';
import { DBSchema, IDBPDatabase, openDB } from 'idb';

/** What this browser remembers about its account. The access token stays in memory only. */
export interface StoredIdentity {
  key: CryptoKeyPair;
  userId: string;
  deviceId: string;
  refreshToken: string;
  refreshTokenExpiresAt: string;
}

interface TaxistesDb extends DBSchema {
  identity: { key: 'current'; value: StoredIdentity };
}

/** IndexedDB keeps `CryptoKey` objects as they are, so the private key is never serialised. */
@Injectable({ providedIn: 'root' })
export class IdentityStore {
  private db?: Promise<IDBPDatabase<TaxistesDb>>;

  private open(): Promise<IDBPDatabase<TaxistesDb>> {
    this.db ??= openDB<TaxistesDb>('taxistes', 1, {
      upgrade(db) {
        db.createObjectStore('identity');
      },
    });
    return this.db;
  }

  async load(): Promise<StoredIdentity | undefined> {
    try {
      return await (await this.open()).get('identity', 'current');
    } catch {
      return undefined; // private mode or storage blocked: behave as signed out
    }
  }

  async save(identity: StoredIdentity): Promise<void> {
    await (await this.open()).put('identity', identity, 'current');
  }

  async clear(): Promise<void> {
    await (await this.open()).delete('identity', 'current');
  }
}
