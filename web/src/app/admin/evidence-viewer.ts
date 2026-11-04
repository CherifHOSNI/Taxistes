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
            @if (previewFailed()) {
              <!-- HEIC: only Safari draws it; the file itself is fine -->
              <p class="small muted">{{ 'admin.evidence.noPreview' | transloco }}</p>
            } @else {
              <img [src]="u" [alt]="'admin.evidence.kind.PHOTO' | transloco" (error)="previewFailed.set(true)" />
            }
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
      @if (e.metadata; as m) {
        <dl class="meta">
          @if (m.takenAt) {
            <dt>{{ 'admin.evidence.meta.takenAt' | transloco }}</dt><dd dir="ltr">{{ m.takenAt }}</dd>
          }
          @if (m.latitude != null && m.longitude != null) {
            <dt>{{ 'admin.evidence.meta.position' | transloco }}</dt>
            <dd dir="ltr">{{ m.latitude | number: '1.5-6' }}, {{ m.longitude | number: '1.5-6' }}
              @if (m.altitude != null) { · {{ m.altitude | number: '1.0-0' }} m }</dd>
          } @else {
            <dt>{{ 'admin.evidence.meta.position' | transloco }}</dt><dd class="muted">{{ 'admin.evidence.meta.none' | transloco }}</dd>
          }
          @if (m.device) {
            <dt>{{ 'admin.evidence.meta.device' | transloco }}</dt><dd dir="ltr">{{ m.device }}</dd>
          }
          @if (m.software) {
            <dt>{{ 'admin.evidence.meta.software' | transloco }}</dt><dd dir="ltr">{{ m.software }}</dd>
          }
          @if (m.author) {
            <dt>{{ 'admin.evidence.meta.author' | transloco }}</dt><dd>{{ m.author }}</dd>
          }
        </dl>
        @if (m.tags?.length) {
          <details>
            <summary class="small">{{ 'admin.evidence.meta.all' | transloco: { n: m.tags!.length } }}</summary>
            <table class="tags small" dir="ltr">
              @for (t of m.tags; track $index) {
                <tr><td class="muted">{{ t.directory }}</td><td>{{ t.name }}</td><td>{{ t.value }}</td></tr>
              }
            </table>
          </details>
        }
      }
      @if (e.sha256) {
        <p class="small muted sha">{{ 'admin.evidence.sha256' | transloco }} <code dir="ltr">{{ e.sha256 }}</code></p>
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
    .meta {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 12px;
      margin: 8px 0;
      font-size: 0.9rem;
    }
    .meta dt {
      color: var(--muted);
    }
    .meta dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .tags td {
      padding: 2px 8px 2px 0;
      vertical-align: top;
      overflow-wrap: anywhere;
    }
    .sha code {
      overflow-wrap: anywhere;
    }
  `,
})
export class EvidenceViewer implements OnDestroy {
  readonly evidence = input.required<EvidenceDto>();
  private readonly api = inject(AdminApi);
  protected readonly lang = inject(LanguageService).current;
  protected readonly megabytes = megabytes;

  protected readonly url = signal<string | null>(null);
  protected readonly previewFailed = signal(false);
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
    const ext = {
      'image/jpeg': 'jpg',
      'image/png': 'png',
      'image/webp': 'webp',
      'image/heic': 'heic',
      'video/mp4': 'mp4',
      'video/quicktime': 'mov',
    };
    return `preuve-${e.id!.slice(0, 8)}.${ext[e.mediaType as keyof typeof ext] ?? 'pdf'}`;
  }

  ngOnDestroy(): void {
    const u = this.url();
    if (u) URL.revokeObjectURL(u);
  }
}
