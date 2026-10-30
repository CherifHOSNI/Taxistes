import { ErrorHandler, Injectable } from '@angular/core';

/**
 * Angular's handler, minus cancellations. Leaving a map page while MapLibre is still loading terminates its
 * workers and rejects their pending messages with an AbortError nobody awaits; that is the intended outcome
 * of the cancellation, not a failure.
 */
@Injectable()
export class AppErrorHandler extends ErrorHandler {
  override handleError(error: unknown): void {
    if (isAbort(error) || isAbort((error as { rejection?: unknown } | null)?.rejection)) return;
    super.handleError(error);
  }
}

function isAbort(error: unknown): boolean {
  return (error as { name?: unknown } | null)?.name === 'AbortError';
}
