import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Polarity, PublicApi, TaxiSummary } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData, typeColor } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { LikedBadge } from '../shared/liked-badge';
import { PlateView } from '../shared/plate-view';

type Criteria = 'plate' | 'number';

/**
 * Public taxi information. The search criteria live in the URL (`?plate=` or `?number=&governorate=`)
 * so a result can be shared; the lookup itself is anonymous. `?qr=1` marks a visit from the QR code stuck in
 * the car: the passenger is asked to check the plate before reporting or praising.
 */
@Component({
  selector: 'app-taxi-page',
  imports: [DatePipe, FormsModule, RouterLink, TranslocoPipe, ErrorMessage, Icon, LikedBadge, PlateView],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './taxi-page.html',
  styleUrl: './taxi-page.css',
})
export class TaxiPage {
  /** Query parameters, bound by the router. */
  readonly plate = input<string>();
  readonly number = input<string>();
  readonly governorate = input<string>();
  readonly qr = input<string>();

  private readonly api = inject(PublicApi);
  private readonly router = inject(Router);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  protected readonly criteria = signal<Criteria>('plate');
  protected readonly plateInput = signal('');
  protected readonly numberInput = signal('');
  protected readonly governorateInput = signal('');

  protected readonly searching = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly matches = signal<TaxiSummary[] | null>(null);
  protected readonly hasCriteria = computed(() =>
    this.criteria() === 'plate' ? !!this.plateInput().trim() : !!this.numberInput().trim(),
  );

  constructor() {
    // Run the search whenever the URL carries criteria (shared link, back button, map search box).
    effect(() => {
      const plate = this.plate()?.trim();
      const number = this.number()?.trim();
      const governorate = this.governorate() ?? '';
      if (plate) {
        this.criteria.set('plate');
        this.plateInput.set(plate);
        this.lookup({ plate });
      } else if (number) {
        this.criteria.set('number');
        this.numberInput.set(number);
        this.governorateInput.set(governorate);
        this.lookup({ number, governorate: governorate || undefined });
      } else {
        this.matches.set(null);
      }
    });
  }

  protected search(): void {
    if (!this.hasCriteria()) return;
    const queryParams =
      this.criteria() === 'plate'
        ? { plate: this.plateInput().trim() }
        : { number: this.numberInput().trim(), governorate: this.governorateInput() || undefined };
    void this.router.navigate([], { queryParams });
  }

  /** Share of praise where reliable reports weigh more, in percent. */
  protected weightedShare(taxi: TaxiSummary): number {
    return Math.round((taxi.weightedPositiveShare ?? 0) * 100);
  }

  /** The report form, filled with this taxi; `kind=positive` opens it as praise. */
  protected reportParams(taxi: TaxiSummary | null, positive: boolean): Record<string, string | undefined> {
    const plate = taxi ? taxi.plate : this.plate()?.trim();
    return {
      kind: positive ? 'positive' : undefined,
      plate: plate || undefined,
      number: plate ? undefined : (taxi?.taxiNumber ?? this.number()?.trim()) || undefined,
      vehicle: taxi?.vehicleKind && taxi.vehicleKind !== 'TAXI' ? taxi.vehicleKind : undefined,
    };
  }

  /** The printable QR sheet of this taxi; a number needs its governorate to name one car. */
  protected qrParams(taxi: TaxiSummary): Record<string, string | undefined> | null {
    if (taxi.plate) return { plate: taxi.plate };
    return taxi.taxiNumber && taxi.governorate?.code
      ? { number: taxi.taxiNumber, governorate: taxi.governorate.code }
      : null;
  }

  /** The list page gets the plate and number too, only to title itself. */
  protected listParams(taxi: TaxiSummary, polarity: Polarity | 'ALL'): Record<string, string | undefined> {
    return { polarity, plate: taxi.plate, number: taxi.taxiNumber };
  }

  protected typeRows(taxi: TaxiSummary): { code: string; label: string; count: number; color: string; share: number }[] {
    const total = taxi.totalReports || 1;
    return Object.entries(taxi.byIncidentType ?? {})
      .map(([code, count]) => ({
        code,
        label: this.ref.typeLabel(code),
        count,
        color: typeColor(this.ref.type(code)),
        share: Math.round((count / total) * 100),
      }))
      .sort((a, b) => b.count - a.count);
  }

  private lookup(criteria: { plate?: string; number?: string; governorate?: string }): void {
    this.searching.set(true);
    this.error.set(null);
    this.api.lookupTaxi(criteria).subscribe({
      next: (res) => {
        this.searching.set(false);
        this.matches.set((res.matches ?? []).filter((m) => (m.totalReports ?? 0) > 0));
      },
      error: (e: unknown) => {
        this.searching.set(false);
        this.matches.set(null);
        this.error.set(e);
      },
    });
  }
}
