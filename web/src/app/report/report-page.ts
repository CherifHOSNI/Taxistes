import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { AreaItem, CreateReportRequest, LocationMode, Polarity, PublicApi, ReportCreated, VEHICLE_KINDS, VehicleKind } from '../api/api';
import { Session } from '../account/session';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData, typeColor } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { Turnstile } from '../shared/turnstile';
import { AreaPicker } from './area-picker';
import { Dictation } from './dictation';
import { LatLon, LocationPicker } from './location-picker';
import { ReportSummary, ReportSummaryDocument } from './report-summary';

/** Value for `<input type="datetime-local">` in the browser's time zone. */
export function toLocalInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export interface ReportDraft {
  incidentType: string;
  vehicleKind: VehicleKind;
  plate: string;
  taxiNumber: string;
  occurredAt: string;
  mode: LocationMode;
  point: LatLon | null;
  area: AreaItem | null;
  description: string;
}

/** The fixed public grid (0.001° ≈ 100 m). APPROXIMATE snaps before sending; the server snaps again. */
export function snap(value: number): number {
  return Math.round(value * 1000) / 1000;
}

/** Maps the form onto `CreateReportRequest`, leaving out everything the reporter left blank. */
export function toRequest(draft: ReportDraft): CreateReportRequest {
  const request: CreateReportRequest = { incidentType: draft.incidentType, vehicleKind: draft.vehicleKind };
  const plate = draft.plate.trim();
  const taxiNumber = draft.taxiNumber.trim();
  const description = draft.description.trim();
  if (plate) request.plate = plate;
  if (taxiNumber) request.taxiNumber = taxiNumber;
  if (description) request.description = description;
  if (draft.occurredAt) request.occurredAt = new Date(draft.occurredAt).toISOString();
  if (draft.mode === 'AREA') {
    // only the picked code: AREA never sends coordinates, even if a pin was dropped before switching
    if (draft.area?.code) request.location = { mode: 'AREA', areaCode: draft.area.code };
  } else if (draft.point) {
    const { lat, lon } = draft.point;
    request.location = {
      mode: draft.mode,
      point: draft.mode === 'EXACT' ? { lat, lon } : { lat: snap(lat), lon: snap(lon) },
    };
  }
  return request;
}

const DESCRIPTION_MAX = 1000;

function vehicleParam(value: string | null): VehicleKind {
  return VEHICLE_KINDS.find((k) => k === value) ?? 'TAXI';
}

@Component({
  selector: 'app-report-page',
  imports: [
    FormsModule, RouterLink, TranslocoPipe, AreaPicker, Dictation, ErrorMessage, Icon, LocationPicker, ReportSummaryDocument,
    Turnstile,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './report-page.html',
  styleUrl: './report-page.css',
})
export class ReportPage {
  private readonly api = inject(PublicApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly session = inject(Session);
  protected readonly lang = inject(LanguageService).current;
  private readonly document = inject(DOCUMENT);

  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  /** NEGATIVE: report a problem. POSITIVE: praise a good taxi (`/report?kind=positive`). */
  protected readonly kind = signal<Polarity>(this.query.get('kind') === 'positive' ? 'POSITIVE' : 'NEGATIVE');
  /** Taxi, taxi collectif or louage (`?vehicle=` from a taxi's page); the types offered depend on it. */
  protected readonly vehicle = signal<VehicleKind>(vehicleParam(this.query.get('vehicle')));
  protected readonly vehicleKinds = VEHICLE_KINDS;
  protected readonly types = computed(() =>
    (this.kind() === 'POSITIVE' ? this.ref.positiveTypes() : this.ref.negativeTypes())
      .filter((t) => !t.vehicleKinds || t.vehicleKinds.includes(this.vehicle())),
  );
  protected readonly incidentType = signal('');
  /** `?plate=` or `?number=`: from a taxi's page, or the QR code stuck in it. */
  protected readonly plate = signal(this.query.get('plate') ?? '');
  protected readonly taxiNumber = signal(this.query.get('number') ?? '');
  protected readonly occurredAt = signal(toLocalInput(new Date()));
  protected readonly mode = signal<LocationMode>('APPROXIMATE');
  protected readonly point = signal<LatLon | null>(null);
  protected readonly area = signal<AreaItem | null>(null);
  protected readonly modes: LocationMode[] = ['APPROXIMATE', 'EXACT', 'AREA'];
  protected readonly description = signal('');

  protected readonly submitted = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly created = signal<ReportCreated | null>(null);
  /** What was sent, for the PDF summary; taken when the server accepts the report. */
  protected readonly summary = signal<ReportSummary | null>(null);
  protected readonly captcha = signal<string | null>(null);
  private readonly turnstile = viewChild(Turnstile);

  protected readonly maxDate = toLocalInput(new Date());
  protected readonly descriptionMax = DESCRIPTION_MAX;
  protected readonly typeColor = typeColor;

  protected readonly needsDescription = computed(() => this.incidentType() === 'OTHER');
  protected readonly errors = computed(() => ({
    type: !this.incidentType(),
    description: this.needsDescription() && !this.description().trim(),
    occurredAt: !this.occurredAt() || new Date(this.occurredAt()).getTime() > Date.now() + 5 * 60_000,
    // praise counts only for an identified taxi (the server also wants a place with a number alone)
    taxi: this.kind() === 'POSITIVE' && !this.plate().trim() && !this.taxiNumber().trim(),
  }));
  protected readonly valid = computed(() => !Object.values(this.errors()).some(Boolean));
  /** The Turnstile check, when the deployment has one, is the last step before sending. */
  protected readonly needsCaptcha = computed(() => !!this.turnstile()?.enabled && !this.captcha());

  protected submit(): void {
    this.submitted.set(true);
    if (!this.valid() || this.needsCaptcha() || this.sending()) return;
    this.sending.set(true);
    this.error.set(null);
    const request = toRequest({
      incidentType: this.incidentType(),
      vehicleKind: this.vehicle(),
      plate: this.plate(),
      taxiNumber: this.taxiNumber(),
      occurredAt: this.occurredAt(),
      mode: this.mode(),
      point: this.point(),
      area: this.area(),
      description: this.description(),
    });
    this.api.createReport(request, this.captcha()).subscribe({
      next: (created) => {
        this.sending.set(false);
        this.created.set(created);
        this.summary.set(this.summaryOf(created));
        window.scrollTo({ top: 0 });
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.error.set(e);
        this.turnstile()?.reset(); // a token is single use
      },
    });
  }

  protected setKind(kind: Polarity): void {
    this.kind.set(kind);
    this.incidentType.set('');
    this.submitted.set(false);
  }

  /** A type of another vehicle (a meter in a louage) is dropped when the vehicle changes. */
  protected setVehicle(kind: VehicleKind): void {
    this.vehicle.set(kind);
    if (!this.types().some((t) => t.code === this.incidentType())) this.incidentType.set('');
  }

  protected reset(): void {
    this.incidentType.set('');
    this.plate.set('');
    this.taxiNumber.set('');
    this.occurredAt.set(toLocalInput(new Date()));
    this.mode.set('APPROXIMATE');
    this.point.set(null);
    this.area.set(null);
    this.description.set('');
    this.submitted.set(false);
    this.error.set(null);
    this.created.set(null);
    this.summary.set(null);
    this.captcha.set(null);
  }

  /** Adds what was dictated after the text already typed. */
  protected appendDescription(said: string): void {
    const text = [this.description().trimEnd(), said].filter(Boolean).join(' ');
    this.description.set(text.slice(0, DESCRIPTION_MAX));
  }

  /** Opens the print dialog on the summary; "Save as PDF" makes the file on the device. */
  protected saveSummary(): void {
    const summary = this.summary();
    if (!summary) return;
    // the browser names the PDF after the page title
    const title = this.document.title;
    this.document.title = `taxistes-${summary.id.slice(0, 8)}`;
    this.document.defaultView?.addEventListener('afterprint', () => (this.document.title = title), { once: true });
    this.document.defaultView?.print();
  }

  private summaryOf(created: ReportCreated): ReportSummary {
    const names = [created.area?.name, created.governorate?.name].filter((n): n is string => !!n);
    return {
      id: created.id!,
      sentAt: created.createdAt ?? new Date().toISOString(),
      typeLabel: this.ref.typeLabel(this.incidentType()),
      occurredAt: new Date(this.occurredAt()).toISOString(),
      // "123 tu 4567" → 123TU4567, which app-plate shows as on the car
      plate: this.plate().replace(/\s+/g, '').toUpperCase(),
      taxiNumber: this.taxiNumber().trim(),
      place: names.length ? [...new Set(names)].join(', ') : null,
      locationMode: created.locationMode ?? null,
      description: this.description().trim(),
    };
  }
}
