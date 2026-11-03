import { HttpClient, HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Observable, catchError, throwError } from 'rxjs';

import { API, ReportStatus } from '../api/api';
import { LanguageService } from '../core/language';
import {
  ClientPlatform,
  EvidenceAccessPage,
  EvidenceDto,
  ModerationAction,
  ModerationReport,
  ModerationStats,
  Queue,
  QueuePage,
  StaffDto,
  StaffRole,
  StaffSession,
  StaffSetupLink,
  VerifiedReport,
  VerifiedReportPage,
} from './staff-session';

const ADMIN = `${API}/admin`;
const PUBLIC_ADMIN = new Set([`${ADMIN}/auth/login`, `${ADMIN}/auth/setup/start`, `${ADMIN}/auth/setup/complete`]);

/**
 * Staff token on `/api/v1/admin/**` (the citizen interceptor skips those). A 401 there means the
 * token expired or was revoked: drop it and go back to the sign-in page.
 */
export const staffInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(ADMIN)) return next(req);
  const session = inject(StaffSession);
  const router = inject(Router);
  const headers: Record<string, string> = { 'Accept-Language': inject(LanguageService).current() };
  const token = PUBLIC_ADMIN.has(req.url) ? null : session.token();
  if (token) headers['Authorization'] = `Bearer ${token}`;
  return next(req.clone({ setHeaders: headers })).pipe(
    catchError((e: unknown) => {
      if (token && e instanceof HttpErrorResponse && e.status === 401) {
        session.clear();
        void router.navigate(['/admin/login']);
      }
      return throwError(() => e);
    }),
  );
};

/** Admin pages other than sign-in and setup need a staff session. */
export const staffSignedIn: CanMatchFn = () => {
  const session = inject(StaffSession);
  return session.signedIn() || inject(Router).createUrlTree(['/admin/login']);
};

export const staffIsAdmin: CanMatchFn = () => inject(StaffSession).isAdmin() || inject(Router).createUrlTree(['/admin']);

/** The moderation queue and report pages; a VERIFIED profile falls through to the evidence pages. */
export const staffIsModerator: CanMatchFn = () => inject(StaffSession).isModerator();

@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);

  queue(queue: Queue, page: number, size: number, platform: ClientPlatform | null): Observable<QueuePage> {
    const params: Record<string, string> = { queue, page: String(page), size: String(size) };
    if (platform) params['platform'] = platform;
    return this.http.get<QueuePage>(`${ADMIN}/reports`, { params });
  }

  stats(): Observable<ModerationStats> {
    return this.http.get<ModerationStats>(`${ADMIN}/stats`);
  }

  report(id: string): Observable<ModerationReport> {
    return this.http.get<ModerationReport>(`${ADMIN}/reports/${encodeURIComponent(id)}`);
  }

  act(id: string, action: ModerationAction, expectedStatus: ReportStatus, note: string): Observable<ModerationReport> {
    return this.http.post<ModerationReport>(`${ADMIN}/reports/${encodeURIComponent(id)}/actions`, {
      action,
      expectedStatus,
      ...(note.trim() ? { note: note.trim() } : {}),
    });
  }

  staff(): Observable<StaffDto[]> {
    return this.http.get<StaffDto[]>(`${ADMIN}/staff`);
  }

  createStaff(email: string, role: StaffRole, organisation: string): Observable<StaffSetupLink> {
    return this.http.post<StaffSetupLink>(`${ADMIN}/staff`, {
      email,
      role,
      ...(role === 'VERIFIED' ? { organisation: organisation.trim() } : {}),
    });
  }

  // --- evidence --------------------------------------------------------------------------

  evidenceReports(plate: string, page: number, size: number): Observable<VerifiedReportPage> {
    const params: Record<string, string> = { page: String(page), size: String(size) };
    if (plate.trim()) params['plate'] = plate.trim();
    return this.http.get<VerifiedReportPage>(`${ADMIN}/evidence/reports`, { params });
  }

  evidenceReport(id: string): Observable<VerifiedReport> {
    return this.http.get<VerifiedReport>(`${ADMIN}/evidence/reports/${encodeURIComponent(id)}`);
  }

  /** The decrypted file. Each call is written to the access log, so only call it when someone asks to see it. */
  evidenceContent(id: string): Observable<Blob> {
    return this.http.get(`${ADMIN}/evidence/${encodeURIComponent(id)}/content`, { responseType: 'blob' });
  }

  acceptEvidence(id: string): Observable<EvidenceDto> {
    return this.http.post<EvidenceDto>(`${ADMIN}/evidence/${encodeURIComponent(id)}/accept`, null);
  }

  rejectEvidence(id: string, note: string): Observable<void> {
    return this.http.post<void>(`${ADMIN}/evidence/${encodeURIComponent(id)}/reject`, note.trim() ? { note: note.trim() } : {});
  }

  accessLog(page: number, size: number): Observable<EvidenceAccessPage> {
    return this.http.get<EvidenceAccessPage>(`${ADMIN}/evidence/access-log`, {
      params: { page: String(page), size: String(size) },
    });
  }

  resetStaff(id: string): Observable<StaffSetupLink> {
    return this.http.post<StaffSetupLink>(`${ADMIN}/staff/${id}/reset`, null);
  }

  setStaffDisabled(id: string, disabled: boolean): Observable<StaffDto> {
    return this.http.post<StaffDto>(`${ADMIN}/staff/${id}/${disabled ? 'disable' : 'enable'}`, null);
  }
}

/** The link to hand to a new staff member: the token sits in the fragment, so it never reaches a server log. */
export function setupUrl(token: string): string {
  return `${location.origin}/admin/setup#${token}`;
}
