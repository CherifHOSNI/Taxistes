import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { API, ReportCard } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData, severityColor } from '../core/reference-data';

/** Anonymised public card: type, date, area (never a quartier), coarse position. Never free text or reporter. */
@Component({
  selector: 'app-report-card-page',
  imports: [DatePipe, RouterLink, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <a routerLink="/" class="small">← {{ 'common.backToMap' | transloco }}</a>
      @if (report.hasValue()) {
        @let r = report.value()!;
        <article class="card">
          <p class="row">
            <span class="dot" [style.background]="severityColor(ref.type(r.incidentType)?.severity)"></span>
            <span class="muted small">{{ 'card.severity' | transloco: { level: ref.type(r.incidentType)?.severity ?? '?' } }}</span>
          </p>
          <h1>{{ ref.typeLabel(r.incidentType) }}</h1>
          @if (ref.type(r.incidentType)?.description) {
            <p class="muted">{{ ref.type(r.incidentType)!.description }}</p>
          }
          <dl class="facts">
            <dt>{{ 'card.when' | transloco }}</dt>
            <dd>{{ r.occurredAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'card.where' | transloco }}</dt>
            <dd>
              {{ r.area?.name ?? ('card.unknownPlace' | transloco) }}
              @if (r.governorate?.name && r.area?.level !== 'GOVERNORATE' && r.governorate?.name !== r.area?.name) { · {{ r.governorate!.name }} }
            </dd>
            <dt>{{ 'card.precision' | transloco }}</dt>
            <dd>{{ 'locationMode.' + r.locationMode | transloco }}</dd>
          </dl>
          <p class="alert small">{{ 'card.privacy' | transloco }}</p>
        </article>
      } @else if (report.error()) {
        <app-error [error]="report.error()" />
      } @else {
        <p class="muted">{{ 'common.loading' | transloco }}</p>
      }
    </div>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 16px;
      margin: 16px 0;
    }
    dt {
      color: var(--muted);
    }
    dd {
      margin: 0;
      font-weight: 500;
    }
  `,
})
export class ReportCardPage {
  readonly id = input.required<string>();
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;
  protected readonly severityColor = severityColor;

  protected readonly report = httpResource<ReportCard>(() => ({
    url: `${API}/reports/${encodeURIComponent(this.id())}`,
    headers: { 'Accept-Language': this.lang() },
  }));
}
