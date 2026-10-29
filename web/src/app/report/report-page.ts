import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { CreateReportRequest, PublicApi, ReportCreated } from '../api/api';
import { Session } from '../account/session';
import { ErrorMessage } from '../core/error-message';
import { ReferenceData, severityColor } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { LatLon, LocationPicker } from './location-picker';

type Precision = 'approximate' | 'exact';

/** Value for `<input type="datetime-local">` in the browser's time zone. */
export function toLocalInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export interface ReportDraft {
  incidentType: string;
  plate: string;
  taxiNumber: string;
  occurredAt: string;
  point: LatLon | null;
  precision: Precision;
  governorateCode: string;
  description: string;
}

/** Maps the form onto `CreateReportRequest`, leaving out everything the reporter left blank. */
export function toRequest(draft: ReportDraft): CreateReportRequest {
  const request: CreateReportRequest = { incidentType: draft.incidentType };
  const plate = draft.plate.trim();
  const taxiNumber = draft.taxiNumber.trim();
  const description = draft.description.trim();
  if (plate) request.plate = plate;
  if (taxiNumber) request.taxiNumber = taxiNumber;
  if (description) request.description = description;
  if (draft.occurredAt) request.occurredAt = new Date(draft.occurredAt).toISOString();
  if (draft.point) {
    request.location = { lat: draft.point.lat, lon: draft.point.lon };
    request.shareExactLocation = draft.precision === 'exact';
  } else if (draft.governorateCode) {
    request.governorateCode = draft.governorateCode;
  }
  return request;
}

const DESCRIPTION_MAX = 1000;

@Component({
  selector: 'app-report-page',
  imports: [FormsModule, RouterLink, TranslocoPipe, ErrorMessage, Icon, LocationPicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './report-page.html',
  styleUrl: './report-page.css',
})
export class ReportPage {
  private readonly api = inject(PublicApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly session = inject(Session);

  protected readonly incidentType = signal('');
  protected readonly plate = signal('');
  protected readonly taxiNumber = signal('');
  protected readonly occurredAt = signal(toLocalInput(new Date()));
  protected readonly point = signal<LatLon | null>(null);
  protected readonly precision = signal<Precision>('approximate');
  protected readonly governorateCode = signal('');
  protected readonly description = signal('');

  protected readonly submitted = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly created = signal<ReportCreated | null>(null);

  protected readonly maxDate = toLocalInput(new Date());
  protected readonly descriptionMax = DESCRIPTION_MAX;
  protected readonly severityColor = severityColor;

  protected readonly needsDescription = computed(() => this.incidentType() === 'OTHER');
  protected readonly errors = computed(() => ({
    type: !this.incidentType(),
    description: this.needsDescription() && !this.description().trim(),
    occurredAt: !this.occurredAt() || new Date(this.occurredAt()).getTime() > Date.now() + 5 * 60_000,
  }));
  protected readonly valid = computed(() => !Object.values(this.errors()).some(Boolean));

  protected submit(): void {
    this.submitted.set(true);
    if (!this.valid() || this.sending()) return;
    this.sending.set(true);
    this.error.set(null);
    const request = toRequest({
      incidentType: this.incidentType(),
      plate: this.plate(),
      taxiNumber: this.taxiNumber(),
      occurredAt: this.occurredAt(),
      point: this.point(),
      precision: this.precision(),
      governorateCode: this.governorateCode(),
      description: this.description(),
    });
    this.api.createReport(request).subscribe({
      next: (created) => {
        this.sending.set(false);
        this.created.set(created);
        window.scrollTo({ top: 0 });
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.error.set(e);
      },
    });
  }

  protected reset(): void {
    this.incidentType.set('');
    this.plate.set('');
    this.taxiNumber.set('');
    this.occurredAt.set(toLocalInput(new Date()));
    this.point.set(null);
    this.precision.set('approximate');
    this.governorateCode.set('');
    this.description.set('');
    this.submitted.set(false);
    this.error.set(null);
    this.created.set(null);
  }
}
