import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';

import { API } from '../api/api';
import type { components } from '../api/schema';

type Schemas = components['schemas'];

export type StaffDto = Schemas['StaffDto'];
export type StaffRole = NonNullable<StaffDto['role']>;
export type StaffSessionDto = Schemas['StaffSession'];
export type StaffSetupLink = Schemas['StaffSetupLink'];
export type TotpEnrolment = Schemas['TotpEnrolment'];
export type Queue = 'PENDING' | 'FLAGGED' | 'EVIDENCE' | 'HIDDEN' | 'ALL';
export type QueueItem = Schemas['QueueItem'];
export type QueuePage = Schemas['QueuePage'];
export type ModerationReport = Schemas['ModerationReportDto'];
export type ModerationAction = NonNullable<Schemas['ModerationActionRequest']['action']>;
export type ModerationStats = Schemas['ModerationStats'];
export type ClientPlatform = NonNullable<QueueItem['platform']>;
export type EvidenceDto = Schemas['EvidenceDto'];
export type VerifiedReport = Schemas['VerifiedReportDto'];
export type VerifiedReportPage = Schemas['VerifiedReportPage'];
export type EvidenceAccessPage = Schemas['EvidenceAccessPage'];

const STORAGE_KEY = 'taxistes.staff';

interface Stored {
  token: string;
  expiresAt: number;
  staff: StaffDto;
}

/**
 * The staff token, kept for this tab only (sessionStorage): closing the tab signs out, and it never
 * mixes with the citizen identity in IndexedDB. There is no refresh token: sign in again when it expires.
 */
@Injectable({ providedIn: 'root' })
export class StaffSession {
  private readonly http = inject(HttpClient);
  private readonly state = signal<Stored | null>(read());

  readonly staff = computed(() => this.state()?.staff ?? null);
  readonly isAdmin = computed(() => this.staff()?.role === 'ADMIN');
  /** Moderators and administrators; a VERIFIED profile only sees evidence. */
  readonly isModerator = computed(() => this.staff()?.role === 'MODERATOR' || this.isAdmin());

  /** Valid token or null; an expired one is dropped. */
  token(): string | null {
    const s = this.state();
    if (!s) return null;
    if (s.expiresAt <= Date.now()) {
      this.clear();
      return null;
    }
    return s.token;
  }

  signedIn(): boolean {
    return this.token() !== null;
  }

  login(email: string, password: string, code: string): Observable<StaffSessionDto> {
    return this.http
      .post<StaffSessionDto>(`${API}/admin/auth/login`, { email, password, code })
      .pipe(tap((s) => this.adopt(s)));
  }

  startSetup(token: string): Observable<TotpEnrolment> {
    return this.http.post<TotpEnrolment>(`${API}/admin/auth/setup/start`, { token });
  }

  completeSetup(token: string, password: string, code: string): Observable<StaffSessionDto> {
    return this.http
      .post<StaffSessionDto>(`${API}/admin/auth/setup/complete`, { token, password, code })
      .pipe(tap((s) => this.adopt(s)));
  }

  /** Signs out on the server (every token of the account) and here. */
  logout(): void {
    if (this.token()) this.http.post(`${API}/admin/auth/logout`, null).subscribe({ error: () => undefined });
    this.clear();
  }

  clear(): void {
    this.state.set(null);
    try {
      sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // storage blocked: nothing was persisted
    }
  }

  private adopt(s: StaffSessionDto): void {
    const stored: Stored = { token: s.accessToken!, expiresAt: Date.parse(s.expiresAt!), staff: s.staff! };
    this.state.set(stored);
    try {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify(stored));
    } catch {
      // storage blocked: the session lasts until reload
    }
  }
}

function read(): Stored | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    const stored = raw ? (JSON.parse(raw) as Stored) : null;
    return stored && stored.expiresAt > Date.now() ? stored : null;
  } catch {
    return null;
  }
}
