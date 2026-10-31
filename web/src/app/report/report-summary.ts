import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { LocationMode } from '../api/api';
import { PlateView } from '../shared/plate-view';

/**
 * What the reporter sent, kept as typed: the description is the reporter's own text, before the server removed
 * contact data from the stored copy. Never the account or pseudonym.
 */
export interface ReportSummary {
  id: string;
  sentAt: string;
  typeLabel: string;
  occurredAt: string;
  /** Normalised (`123TU4567`) when it has the usual form. */
  plate: string;
  taxiNumber: string;
  place: string | null;
  locationMode: LocationMode | null;
  description: string;
}

/**
 * The summary document, laid out for paper. Hidden on screen; the browser's print dialog turns it into a PDF on
 * the device ("Save as PDF"), so nothing is sent anywhere. No QR code or signature (decision of 2026-10-31).
 */
@Component({
  selector: 'app-report-summary',
  imports: [DatePipe, TranslocoPipe, PlateView],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'print-summary' },
  template: `
    @let s = summary();
    <header>
      <p class="brand">Taxistes</p>
      <h1>{{ 'summary.title' | transloco }}</h1>
    </header>
    <dl>
      <dt>{{ 'summary.reference' | transloco }}</dt>
      <dd><span dir="ltr" class="mono">{{ s.id }}</span></dd>
      <dt>{{ 'summary.sentAt' | transloco }}</dt>
      <dd>{{ s.sentAt | date: 'medium' : undefined : lang() }}</dd>
      <dt>{{ 'summary.type' | transloco }}</dt>
      <dd>{{ s.typeLabel }}</dd>
      <dt>{{ 'summary.occurredAt' | transloco }}</dt>
      <dd>{{ s.occurredAt | date: 'medium' : undefined : lang() }}</dd>
      <dt>{{ 'summary.plate' | transloco }}</dt>
      <dd>
        @if (s.plate) {
          <app-plate [plate]="s.plate" [lang]="lang()" />
        } @else {
          {{ 'summary.notGiven' | transloco }}
        }
      </dd>
      <dt>{{ 'summary.taxiNumber' | transloco }}</dt>
      <dd>{{ s.taxiNumber || ('summary.notGiven' | transloco) }}</dd>
      <dt>{{ 'summary.place' | transloco }}</dt>
      <dd>
        {{ s.place ?? ('summary.notGiven' | transloco) }}
        @if (s.place && s.locationMode) { ({{ 'locationMode.' + s.locationMode | transloco }}) }
      </dd>
    </dl>
    <h2>{{ 'summary.description' | transloco }}</h2>
    <p class="description">{{ s.description || ('summary.notGiven' | transloco) }}</p>
    <footer>
      <p>{{ 'summary.notComplaint' | transloco }}</p>
      <p>{{ 'summary.generated' | transloco: { date: (generatedAt | date: 'medium' : undefined : lang()) } }}</p>
    </footer>
  `,
})
export class ReportSummaryDocument {
  readonly summary = input.required<ReportSummary>();
  readonly lang = input.required<string>();
  protected readonly generatedAt = new Date();
}
