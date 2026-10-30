import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { API, Ranking, TaxiSummary } from '../api/api';
import { LanguageService } from '../core/language';
import { ErrorMessage } from '../core/error-message';
import { Icon } from '../shared/icon';
import { formatPlate } from '../shared/plate';

/** Landing page: the 3 best and the 3 worst taxis, a plate search and the two ways to report. */
@Component({
  selector: 'app-home-page',
  imports: [FormsModule, RouterLink, TranslocoPipe, ErrorMessage, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './home-page.html',
  styleUrl: './home-page.css',
})
export class HomePage {
  private readonly router = inject(Router);
  protected readonly lang = inject(LanguageService).current;

  protected readonly ranking = httpResource<Ranking>(() => ({
    url: `${API}/taxis/ranking`,
    headers: { 'Accept-Language': this.lang() },
  }));
  protected readonly plate = signal('');

  protected searchPlate(): void {
    const plate = this.plate().trim();
    if (plate) void this.router.navigate(['/taxi'], { queryParams: { plate } });
  }

  protected plateOf(taxi: TaxiSummary): string {
    return formatPlate(taxi.plate, this.lang());
  }

  /** Share of positive reports, in percent. */
  protected positiveShare(taxi: TaxiSummary): number {
    return taxi.totalReports ? Math.round(((taxi.positiveReports ?? 0) / taxi.totalReports) * 100) : 0;
  }

  /** Taxi page query: the plate when there is one, else the number and governorate. */
  protected lookupParams(taxi: TaxiSummary): Record<string, string> {
    if (taxi.plate) return { plate: taxi.plate };
    const params: Record<string, string> = { number: taxi.taxiNumber ?? '' };
    if (taxi.governorate?.code) params['governorate'] = taxi.governorate.code;
    return params;
  }
}
