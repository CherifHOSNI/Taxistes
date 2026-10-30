import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import {
  API,
  AuthSession,
  ChallengeResponse,
  DeviceList,
  IdentityDocumentType,
  KeyProof,
  MeResponse,
  OwnReportPage,
  TokenResponse,
  captchaHeaders,
} from '../api/api';
import type { components } from '../api/schema';

type RecoverRequest = components['schemas']['RecoverRequest'];

/** `/auth/*` never carries a bearer token; `/me/*` always does (see `apiInterceptor`). */
@Injectable({ providedIn: 'root' })
export class AccountApi {
  private readonly http = inject(HttpClient);

  challenge(): Observable<ChallengeResponse> {
    return this.http.post<ChallengeResponse>(`${API}/auth/challenge`, null);
  }

  register(key: KeyProof, locale: string, captcha?: string | null): Observable<AuthSession> {
    return this.http.post<AuthSession>(
      `${API}/auth/device/register`,
      { key, platform: 'WEB', locale },
      { headers: captchaHeaders(captcha) },
    );
  }

  login(deviceId: string, challenge: string, signature: string): Observable<TokenResponse> {
    return this.http.post<TokenResponse>(`${API}/auth/device/login`, { deviceId, challenge, signature });
  }

  refresh(refreshToken: string): Observable<TokenResponse> {
    return this.http.post<TokenResponse>(`${API}/auth/refresh`, { refreshToken });
  }

  logout(refreshToken: string): Observable<void> {
    return this.http.post<void>(`${API}/auth/logout`, { refreshToken });
  }

  recover(request: Omit<RecoverRequest, 'platform'>): Observable<AuthSession> {
    return this.http.post<AuthSession>(`${API}/auth/recover`, { ...request, platform: 'WEB' });
  }

  emailRecoveryCode(email: string): Observable<void> {
    return this.http.post<void>(`${API}/auth/recover/email`, { email });
  }

  me(): Observable<MeResponse> {
    return this.http.get<MeResponse>(`${API}/me`);
  }

  updateMe(patch: { locale?: string; regeneratePseudonym?: boolean; pseudonym?: string }): Observable<MeResponse> {
    return this.http.patch<MeResponse>(`${API}/me`, patch);
  }

  erase(withdrawReports: boolean): Observable<void> {
    return this.http.delete<void>(`${API}/me`, { params: { withdrawReports } });
  }

  /** Only a hash of the number is kept by the server; it is never shown again. */
  declareIdentityDocument(type: IdentityDocumentType, number: string): Observable<MeResponse> {
    return this.http.post<MeResponse>(`${API}/me/identity-document`, { type, number });
  }

  removeIdentityDocument(): Observable<void> {
    return this.http.delete<void>(`${API}/me/identity-document`);
  }

  myReports(page: number, size = 20): Observable<OwnReportPage> {
    return this.http.get<OwnReportPage>(`${API}/me/reports`, { params: { page, size } });
  }

  withdraw(reportId: string): Observable<void> {
    return this.http.delete<void>(`${API}/me/reports/${encodeURIComponent(reportId)}`);
  }

  devices(): Observable<DeviceList> {
    return this.http.get<DeviceList>(`${API}/me/devices`);
  }

  revokeDevice(deviceId: string): Observable<void> {
    return this.http.delete<void>(`${API}/me/devices/${encodeURIComponent(deviceId)}`);
  }

  newRecoveryCode(): Observable<{ recoveryCode?: string }> {
    return this.http.post<{ recoveryCode?: string }>(`${API}/me/recovery-code`, null);
  }

  startRecoveryEmail(email: string): Observable<void> {
    return this.http.post<void>(`${API}/me/recovery/email`, { email });
  }

  confirmRecoveryEmail(email: string, code: string): Observable<MeResponse> {
    return this.http.post<MeResponse>(`${API}/me/recovery/email/confirm`, { email, code });
  }

  removeRecoveryEmail(): Observable<void> {
    return this.http.delete<void>(`${API}/me/recovery/email`);
  }
}
