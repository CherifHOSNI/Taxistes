import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { AdminApi } from './admin-api';
import { EvidenceViewer } from './evidence-viewer';
import { VerifiedReport } from './staff-session';

/** One published report and its accepted files, as a verified profile sees it. */
@Component({
  selector: 'app-admin-evidence-report-page',
  imports: [DatePipe, RouterLink, TranslocoPipe, ErrorMessage, EvidenceViewer],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <a routerLink="/admin/evidence" class="small">← {{ 'admin.nav.evidence' | transloco }}</a>
      <app-error [error]="error()" />
      @if (report(); as r) {
        <article class="card">
          <h1>{{ ref.typeLabel(r.incidentType!) }}</h1>
          <dl class="facts">
            <dt>{{ 'admin.report.occurred' | transloco }}</dt>
            <dd>{{ r.occurredAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'admin.report.created' | transloco }}</dt>
            <dd>{{ r.createdAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'admin.report.taxi' | transloco }}</dt>
            <dd dir="ltr">{{ r.rawPlate ?? '—' }} / {{ r.rawTaxiNumber ?? '—' }}</dd>
            <dt>{{ 'admin.report.place' | transloco }}</dt>
            <dd>
              {{ r.area?.name ?? '—' }}
              @if (r.governorate?.name && r.governorate!.name !== r.area?.name) { · {{ r.governorate!.name }} }
            </dd>
          </dl>
          <h2>{{ 'admin.report.description' | transloco }}</h2>
          @if (r.description) {
            <blockquote>{{ r.description }}</blockquote>
          } @else {
            <p class="muted">{{ 'admin.report.noDescription' | transloco }}</p>
          }
        </article>
        <section class="card">
          <h2>{{ 'admin.evidence.heading' | transloco }}</h2>
          <p class="small muted">{{ 'admin.evidence.logged' | transloco }}</p>
          @for (e of r.evidence; track e.id) {
            <app-evidence-viewer [evidence]="e" />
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
  `,
})
export class AdminEvidenceReportPage implements OnInit {
  readonly id = input.required<string>();
  private readonly api = inject(AdminApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  protected readonly report = signal<VerifiedReport | null>(null);
  protected readonly error = signal<unknown>(null);

  ngOnInit(): void {
    this.api.evidenceReport(this.id()).subscribe({
      next: (r) => this.report.set(r),
      error: (e: unknown) => this.error.set(e),
    });
  }
}
