import { HttpErrorResponse } from '@angular/common/http';

import { Problem } from '../api/api';

/**
 * Translation key or server message for an error. The server already localises `detail`
 * through `Accept-Language`, so it is preferred over a generic message.
 */
export function problemOf(error: unknown): { key?: string; detail?: string; status: number; problem?: Problem } {
  if (!(error instanceof HttpErrorResponse)) return { key: 'errors.unexpected', status: 0 };
  if (error.status === 0) return { key: 'errors.offline', status: 0 };
  const problem = typeof error.error === 'object' && error.error ? (error.error as Problem) : undefined;
  if (error.status === 429) return { key: 'errors.rateLimited', detail: problem?.detail, status: 429, problem };
  if (problem?.detail) return { detail: problem.detail, status: error.status, problem };
  return { key: error.status >= 500 ? 'errors.server' : 'errors.unexpected', status: error.status, problem };
}
