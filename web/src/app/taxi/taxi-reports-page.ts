import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Polarity, PublicApi, ReportCard } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData, typeColor } from '../core/reference-data';
import { ReliabilityBadge } from '../shared/reliability-badge';
import { formatPlate } from '../shared/plate';

const PAGE_SIZE = 20;
type Filter = Polarity | 'ALL';
const FILTERS: Filter[] = ['NEGATIVE', 'POSITIVE', 'ALL'];

/**
 * The published reports of one taxi, problems or praise, as public cards (type, date, coarse place, reliability,
 * the author's pseudonym). Reached from the taxi search; the filter lives in the URL so a list can be shared.
 */
@Component({
  selector: 'app-taxi-reports-page',
  imports: [DatePipe, RouterLink, TranslocoPipe, ErrorMessage, ReliabilityBadge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <a routerLink="/taxi" [queryParams]="backParams()" class="small">← {{ 'taxiReports.back' | transloco }}</a>
      <h1>
        {{ 'taxiReports.title' | transloco }}
        @if (plate()) {
          <span class="plate ltr-input">{{ plateLabel() }}</span>
        }
        @if (number()) {
          <span class="chip">{{ 'taxi.numberShort' | transloco: { number: number() } }}</span>
        }
      </h1>

      <div class="segmented" role="radiogroup" [attr.aria-label]="'taxiReports.filter' | transloco">
        @for (f of filters; track f) {
          <label>
            <input type="radio" name="polarity" [checked]="filter() === f" (change)="setFilter(f)" />
            <span>{{ 'taxiReports.' + f | transloco }}</span>
          </label>
        }
      </div>

      <app-error [error]="error()" />

      <section class="card" aria-live="polite">
        @if (loaded() && items().length === 0) {
          <p class="muted">{{ 'taxiReports.empty' | transloco }}</p>
        } @else {
          <p class="muted small">{{ 'taxiReports.count' | transloco: { count: total() } }}</p>
        }
        <ul class="reports">
          @for (r of items(); track r.id) {
            <li>
              <a class="report" [routerLink]="['/reports', r.id]">
                <span class="report-main">
                  <span class="type">
                    <span class="dot" [style.background]="typeColor(ref.type(r.incidentType))"></span>
                    <strong>{{ ref.typeLabel(r.incidentType) }}</strong>
                  </span>
                  <app-reliability-badge [level]="r.reliability" />
                </span>
                <span class="muted small">
                  {{ r.occurredAt | date: 'medium' : undefined : lang() }}
                  @if (r.area?.name) { · {{ r.area!.name }} }
                  · {{ 'card.author' | transloco }} {{ r.author ?? ('card.anonymous' | transloco) }}
                </span>
              </a>
            </li>
          }
        </ul>
        @if (loading()) {
          <p class="muted">{{ 'common.loading' | transloco }}</p>
        } @else if (items().length < total()) {
          <button type="button" class="btn btn-small" (click)="load(page + 1)">{{ 'taxiReports.more' | transloco }}</button>
        }
      </section>
      <p class="alert small">{{ 'taxi.disclaimer' | transloco }}</p>
    </div>
  `,
  styles: `
    h1 {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
    }
    .segmented {
      margin-block-end: 16px;
    }
    .reports {
      list-style: none;
      margin: 0 0 12px;
      padding: 0;
    }
    .reports li {
      border-block-end: 1px solid var(--border);
    }
    .reports li:last-child {
      border-block-end: none;
    }
    .report {
      display: grid;
      gap: 4px;
      padding-block: 12px;
      color: inherit;
      text-decoration: none;
    }
    .report:hover strong,
    .report:focus-visible strong {
      text-decoration: underline;
    }
    .report-main {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
    }
    .type {
      display: inline-flex;
      align-items: center;
      gap: 8px;
    }
  `,
})
export class TaxiReportsPage {
  /** Route and query parameters, bound by the router. */
  readonly id = input.required<string>();
  readonly polarity = input<string>();
  readonly plate = input<string>();
  readonly number = input<string>();

  private readonly api = inject(PublicApi);
  private readonly router = inject(Router);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;
  protected readonly typeColor = typeColor;
  protected readonly filters = FILTERS;

  protected readonly filter = computed<Filter>(() => {
    const p = this.polarity()?.toUpperCase();
    return FILTERS.includes(p as Filter) ? (p as Filter) : 'ALL';
  });
  protected readonly plateLabel = computed(() => formatPlate(this.plate(), this.lang()));
  protected readonly backParams = computed(() => (this.plate() ? { plate: this.plate() } : { number: this.number() }));

  protected readonly items = signal<ReportCard[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly loaded = signal(false);
  protected readonly error = signal<unknown>(null);
  protected page = 0;

  constructor() {
    // Reload from the first page when the taxi, the filter or the language (labels, place names) changes.
    effect(() => {
      this.id();
      this.filter();
      this.lang();
      untracked(() => this.load(0));
    });
  }

  protected setFilter(filter: Filter): void {
    void this.router.navigate([], { queryParams: { polarity: filter }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected load(page: number): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.taxiReports(this.id(), this.filter(), page, PAGE_SIZE).subscribe({
      next: (res) => {
        this.page = page;
        this.items.update((list) => (page === 0 ? (res.items ?? []) : [...list, ...(res.items ?? [])]));
        this.total.set(res.totalItems ?? 0);
        this.loading.set(false);
        this.loaded.set(true);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(e);
      },
    });
  }
}
