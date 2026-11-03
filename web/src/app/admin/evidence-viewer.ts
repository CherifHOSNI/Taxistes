import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnDestroy, inject, input, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { AdminApi } from './admin-api';
import { EvidenceDto } from './staff-session';

/** "1,2 Mo" style size, in the reader's language. */
export function megabytes(bytes: number | undefined): number {
  return Math.round(((bytes ?? 0) / (1024 * 1024)) * 10) / 10;
}

/**
 * One evidence file. Nothing is downloaded until the person asks: every opening is written to the access
 * log, so merely loading a page must not count as looking. The decrypted bytes stay in this tab (a blob URL,
 * revoked when the viewer goes away).
 */
@Component({
  selector: 'app-evidence-viewer',
  imports: [DatePipe, DecimalPipe, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let e = evidence();
    <div class="evidence">
      <div class="row">
        <strong>{{ 'admin.evidence.kind.' + e.kind | transloco }}</strong>
        <span class="small muted">
          {{ megabytes(e.sizeBytes) | number: '1.1-1' : lang() }} {{ 'admin.evidence.mb' | transloco }}
          @if (e.durationMs) { · {{ e.durationMs / 1000 | number: '1.0-0' : lang() }} s }
          · {{ e.createdAt | date: 'short' : undefined : lang() }}
        </span>
        @if (e.status === 'PENDING') {
          <span class="chip chip-PENDING">{{ 'admin.evidence.status.PENDING' | transloco }}</span>
        }
        <span class="spacer"></span>
        @if (!url()) {
          <button type="button" class="btn btn-small" [disabled]="loading()" (click)="open()">
            {{ (loading() ? 'common.loading' : 'admin.evidence.open') | transloco }}
          </button>
        }
      </div>
      <app-error [error]="error()" />
      @if (url(); as u) {
        @switch (e.kind) {
          @case ('PHOTO') {
            <img [src]="u" [alt]="'admin.evidence.kind.PHOTO' | transloco" />
          }
          @case ('VIDEO') {
            <video [src]="u" controls preload="metadata"></video>
          }
          @default {
            <p><a [href]="u" target="_blank" rel="noopener">{{ 'admin.evidence.openPdf' | transloco }}</a></p>
          }
        }
        <p class="small"><a [href]="u" [attr.download]="filename()">{{ 'admin.evidence.download' | transloco }}</a></p>
      }
    </div>
  `,
  styles: `
    .evidence {
      padding: 10px 0;
      border-block-end: 1px solid var(--border);
    }
    img,
    video {
      display: block;
      max-width: 100%;
      max-height: 70vh;
      margin-block-start: 8px;
      border-radius: 6px;
      background: #000;
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class EvidenceViewer implements OnDestroy {
  readonly evidence = input.required<EvidenceDto>();
  private readonly api = inject(AdminApi);
  protected readonly lang = inject(LanguageService).current;
  protected readonly megabytes = megabytes;

  protected readonly url = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<unknown>(null);

  protected open(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    this.api.evidenceContent(this.evidence().id!).subscribe({
      next: (blob) => {
        this.loading.set(false);
        this.url.set(URL.createObjectURL(blob));
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(e);
      },
    });
  }

  protected filename(): string {
    const e = this.evidence();
    const ext = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp', 'video/mp4': 'mp4', 'video/quicktime': 'mov' };
    return `preuve-${e.id!.slice(0, 8)}.${ext[e.mediaType as keyof typeof ext] ?? 'pdf'}`;
  }

  ngOnDestroy(): void {
    const u = this.url();
    if (u) URL.revokeObjectURL(u);
  }
}
