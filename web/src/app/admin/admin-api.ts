import { HttpClient, HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Observable, catchError, throwError } from 'rxjs';

import { API, ReportStatus } from '../api/api';
import { LanguageService } from '../core/language';
import {
  ClientPlatform,
  ModerationAction,
  ModerationReport,
  ModerationStats,
  Queue,
  QueuePage,
  StaffDto,
  StaffRole,
  StaffSession,
  StaffSetupLink,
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

  createStaff(email: string, role: StaffRole): Observable<StaffSetupLink> {
    return this.http.post<StaffSetupLink>(`${ADMIN}/staff`, { email, role });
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
