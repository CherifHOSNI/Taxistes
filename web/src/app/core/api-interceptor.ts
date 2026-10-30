import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';

import { API } from '../api/api';
import { Session } from '../account/session';
import { installId } from './install-id';
import { LanguageService } from './language';

const FLAG = new RegExp(`^${API}/reports/[^/]+/flag$`);

/** Account-only routes (own reports, flags); a report submission carries the token only when signed in. */
function wantsToken(req: HttpRequest<unknown>): boolean {
  return (
    req.url.startsWith(`${API}/me`) ||
    (req.method === 'POST' && (req.url === `${API}/reports` || FLAG.test(req.url)))
  );
}

/**
 * Adds the headers every API call carries (language, install id, platform) and the bearer
 * token where it belongs. `/auth/*` never gets one, so a stale token can't break signing in.
 */
export const apiInterceptor: HttpInterceptorFn = (req, next) => {
  // staff calls carry their own token (staffInterceptor), never the citizen's
  if (!req.url.startsWith(API) || req.url.startsWith(`${API}/admin`)) return next(req);
  const session = inject(Session);
  const lang = inject(LanguageService).current();

  const base = req.clone({
    setHeaders: { 'Accept-Language': lang, 'X-Install-Id': installId(), 'X-Client-Platform': 'WEB' },
  });
  if (!wantsToken(req)) return next(base);

  const send = (force: boolean) =>
    from(session.token(force)).pipe(
      switchMap((token) => next(token ? base.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : base)),
    );

  // A 401 with a token that looked valid (server restarted, key rotated): renew once and retry.
  return send(false).pipe(
    catchError((e: unknown) =>
      e instanceof HttpErrorResponse && e.status === 401 && session.signedIn() ? send(true) : throwError(() => e),
    ),
  );
};
