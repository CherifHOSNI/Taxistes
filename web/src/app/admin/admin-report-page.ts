import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { Observable, switchMap } from 'rxjs';

import { ReportStatus } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { AdminApi } from './admin-api';
import { EvidenceViewer } from './evidence-viewer';
import { EvidenceDto, ModerationAction, ModerationReport } from './staff-session';

/** Which decisions make sense from each status (the server enforces the same rules). */
function actionsFor(status: ReportStatus | undefined, openFlags: number): ModerationAction[] {
  const actions: ModerationAction[] = [];
  if (status === 'PENDING' || status === 'HIDDEN') actions.push('PUBLISH');
  if (status === 'PENDING' || status === 'PUBLISHED') actions.push('HIDE');
  if (status === 'PENDING' || status === 'PUBLISHED' || status === 'HIDDEN') actions.push('REMOVE');
  if (openFlags > 0) actions.push('DISMISS_FLAGS');
  return actions;
}

export interface TextSegment {
  text: string;
  hint: boolean;
}

/** Cuts the text around the server's name hints (UTF-16 offsets, as in JavaScript), for <mark>. */
export function segments(text: string, hints: readonly { start?: number; end?: number }[] = []): TextSegment[] {
  const out: TextSegment[] = [];
  let at = 0;
  for (const { start = 0, end = 0 } of [...hints].sort((a, b) => (a.start ?? 0) - (b.start ?? 0))) {
    if (start < at || end <= start || end > text.length) continue;
    if (start > at) out.push({ text: text.slice(at, start), hint: false });
    out.push({ text: text.slice(start, end), hint: true });
    at = end;
  }
  if (at < text.length) out.push({ text: text.slice(at), hint: false });
  return out;
}

@Component({
  selector: 'app-admin-report-page',
  imports: [DatePipe, DecimalPipe, FormsModule, RouterLink, TranslocoPipe, ErrorMessage, EvidenceViewer],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <a routerLink="/admin" class="small">← {{ 'admin.nav.queue' | transloco }}</a>
      <app-error [error]="error()" />
      @if (report(); as r) {
        <article class="card">
          <div class="row">
            <h1>{{ ref.typeLabel(r.incidentType!) }}</h1>
            <span class="chip" [class]="'chip-' + r.status">{{ 'status.' + r.status | transloco }}</span>
          </div>
          <dl class="facts">
            <dt>{{ 'admin.report.occurred' | transloco }}</dt>
            <dd>{{ r.occurredAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'admin.report.created' | transloco }}</dt>
            <dd>{{ r.createdAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'admin.report.source' | transloco }}</dt>
            <dd>
              {{ r.platform ? ('platform.' + r.platform | transloco) : '?' }} ·
              {{ 'admin.attestation.' + (r.attestation ?? 'NONE') | transloco }} · {{ r.language }}
            </dd>
            <dt>{{ 'admin.report.sameReporter' | transloco }}</dt>
            <dd>{{ r.sameReporterReports }}</dd>
            <dt>{{ 'admin.report.taxi' | transloco }}</dt>
            <dd dir="ltr">{{ r.rawPlate ?? '—' }} / {{ r.rawTaxiNumber ?? '—' }}</dd>
            <dt>{{ 'admin.report.place' | transloco }}</dt>
            <dd>
              {{ r.area?.name ?? '—' }}
              @if (r.municipality?.name && r.municipality.name !== r.area?.name) { · {{ r.municipality!.name }} }
              @if (r.delegation?.name) { · {{ r.delegation!.name }} }
              @if (r.governorate?.name) { · {{ r.governorate!.name }} }
            </dd>
            <dt>{{ 'card.precision' | transloco }}</dt>
            <dd>
              {{ r.locationMode ? ('locationMode.' + r.locationMode | transloco) : '—' }}
              @if (r.point) { · <span dir="ltr">{{ r.point.lat | number: '1.5-5' }}, {{ r.point.lon | number: '1.5-5' }}</span> }
            </dd>
          </dl>
          <h2>{{ 'admin.report.description' | transloco }}</h2>
          @if (r.description) {
            <blockquote [attr.lang]="r.language">@for (part of segments(r.description, r.nameHints); track $index) {@if (part.hint) {<mark>{{ part.text }}</mark>} @else {<span>{{ part.text }}</span>}}</blockquote>
            @if (r.nameHints?.length) {
              <p class="muted">{{ 'admin.report.nameHints' | transloco }}</p>
            }
          } @else {
            <p class="muted">{{ 'admin.report.noDescription' | transloco }}</p>
          }
        </article>

        @if (actions().length) {
          <section class="card">
            <h2>{{ 'admin.report.decide' | transloco }}</h2>
            <div class="field">
              <label for="note">{{ 'admin.report.note' | transloco }} <span class="muted">({{ 'common.optional' | transloco }})</span></label>
              <textarea id="note" rows="2" maxlength="500" [ngModel]="note()" (ngModelChange)="note.set($event)"></textarea>
            </div>
            <div class="row">
              @for (a of actions(); track a) {
                <button type="button" class="btn" [class.btn-primary]="a === 'PUBLISH'" [class.btn-danger]="a === 'REMOVE'"
                  [disabled]="busy()" (click)="act(a)">{{ 'admin.action.' + a | transloco }}</button>
              }
            </div>
            <p class="small muted">{{ 'admin.report.removeFinal' | transloco }}</p>
          </section>
        }

        @if (r.evidence?.length) {
          <section class="card">
            <h2>{{ 'admin.evidence.heading' | transloco }} ({{ r.evidence!.length }})</h2>
            <p class="small muted">{{ 'admin.evidence.review' | transloco }}</p>
            @for (e of r.evidence; track e.id) {
              <app-evidence-viewer [evidence]="e" />
              <div class="row evidence-actions">
                @if (e.status === 'PENDING') {
                  <button type="button" class="btn btn-small btn-primary" [disabled]="busy()" (click)="accept(e)">
                    {{ 'admin.evidence.accept' | transloco }}
                  </button>
                } @else {
                  <span class="chip chip-PUBLISHED">{{ 'admin.evidence.status.ACCEPTED' | transloco }}</span>
                }
                <button type="button" class="btn btn-small btn-danger" [disabled]="busy()" (click)="reject(e)">
                  {{ 'admin.evidence.reject' | transloco }}
                </button>
              </div>
            }
          </section>
        }

        <section class="card">
          <h2>{{ 'admin.report.flags' | transloco }} ({{ r.flags?.length ?? 0 }})</h2>
          @for (f of r.flags; track f.id) {
            <p>
              <span class="chip" [class.chip-HIDDEN]="f.status === 'OPEN'">{{ 'admin.flagStatus.' + f.status | transloco }}</span>
              <strong>{{ 'flag.reason.' + f.reason | transloco }}</strong>
              <span class="small muted">{{ f.createdAt | date: 'short' : undefined : lang() }}</span>
              @if (f.comment) { <br /><span class="comment">« {{ f.comment }} »</span> }
            </p>
          } @empty {
            <p class="muted">{{ 'admin.report.noFlags' | transloco }}</p>
          }
        </section>

        <section class="card">
          <h2>{{ 'admin.report.history' | transloco }}</h2>
          @for (h of r.history; track $index) {
            <p class="small">
              {{ h.createdAt | date: 'short' : undefined : lang() }} —
              <strong>{{ 'admin.action.' + h.action | transloco }}</strong>
              ({{ 'status.' + h.fromStatus | transloco }} → {{ 'status.' + h.toStatus | transloco }})
              · <span dir="ltr">{{ h.staffEmail ?? ('admin.report.automatic' | transloco) }}</span>
              @if (h.note) { <br />« {{ h.note }} » }
            </p>
          } @empty {
            <p class="muted">{{ 'admin.report.noHistory' | transloco }}</p>
          }
        </section>
      } @else if (!error()) {
        <p class="muted">{{ 'common.loading' | transloco }}</p>
      }
    </div>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 6px 16px;
      margin: 12px 0 16px;
    }
    dt {
      color: var(--muted);
    }
    dd {
      margin: 0;
    }
    blockquote {
      margin: 0;
      padding: 12px 16px;
      border-inline-start: 4px solid var(--taxi);
      background: var(--bg);
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .comment {
      overflow-wrap: anywhere;
    }
    .evidence-actions {
      margin: 8px 0 12px;
    }
    mark {
      background: color-mix(in srgb, var(--warning) 30%, white);
      color: inherit;
      border-radius: 3px;
      padding-inline: 2px;
    }
  `,
})
export class AdminReportPage implements OnInit {
  readonly id = input.required<string>();
  private readonly api = inject(AdminApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;
  protected readonly segments = segments;

  protected readonly report = signal<ModerationReport | null>(null);
  protected readonly note = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly actions = computed(() => {
    const r = this.report();
    const open = (r?.flags ?? []).filter((f) => f.status === 'OPEN').length;
    return actionsFor(r?.status, open);
  });

  ngOnInit(): void {
    this.api.report(this.id()).subscribe({
      next: (r) => this.report.set(r),
      error: (e: unknown) => this.error.set(e),
    });
  }

  protected accept(e: EvidenceDto): void {
    this.evidenceCall(this.api.acceptEvidence(e.id!));
  }

  /** Rejecting deletes the file: the note (optional) says why, for the log. */
  protected reject(e: EvidenceDto): void {
    this.evidenceCall(this.api.rejectEvidence(e.id!, this.note()));
  }

  private evidenceCall(call: Observable<unknown>): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    call.pipe(switchMap(() => this.api.report(this.id()))).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.note.set('');
        this.report.set(updated);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(e);
      },
    });
  }

  protected act(action: ModerationAction): void {
    const r = this.report();
    if (!r?.status || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.api.act(this.id(), action, r.status, this.note()).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.note.set('');
        this.report.set(updated);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(e);
      },
    });
  }
}
