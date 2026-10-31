import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { OwnReport } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { PlateView } from '../shared/plate-view';
import { ReferenceData } from '../core/reference-data';
import { ReliabilityBadge } from '../shared/reliability-badge';
import { AccountApi } from './account-api';

const PAGE_SIZE = 20;

/** The signed-in user's own reports, exactly as submitted. Only ever shown to their author. */
@Component({
  selector: 'app-my-reports',
  imports: [DatePipe, TranslocoPipe, ErrorMessage, ReliabilityBadge, PlateView],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <h2>{{ 'account.reports.title' | transloco }}</h2>
      <app-error [error]="error()" />
      @if (items().length === 0 && loaded()) {
        <p class="muted">{{ 'account.reports.empty' | transloco }}</p>
      }
      <ul class="reports">
        @for (r of items(); track r.id) {
          <li>
            <div class="report-main">
              <strong>{{ ref.typeLabel(r.incidentType) }}</strong>
              <span class="chip" [class]="'chip-' + r.status">{{ 'status.' + r.status | transloco }}</span>
              <app-reliability-badge [level]="r.reliability" />
            </div>
            <div class="muted small">
              {{ r.occurredAt | date: 'medium' : undefined : lang() }}
              @if (r.area?.name) { · {{ r.area!.name }} }
              @if (r.plate) { · <app-plate [plate]="r.plate" [lang]="lang()" /> }
              @if (r.taxiNumber) { · {{ 'taxi.numberShort' | transloco: { number: r.taxiNumber } }} }
              · {{ 'locationMode.' + r.locationMode | transloco }}
            </div>
            @if (r.description) {
              <p class="description small">{{ r.description }}</p>
            }
            @if (r.status !== 'WITHDRAWN' && r.status !== 'REMOVED' && !r.withdrawable) {
              <p class="muted small">{{ 'account.reports.withdrawClosed' | transloco }}</p>
            }
            @if (r.withdrawable) {
              @if (confirming() === r.id) {
                <div class="row">
                  <span class="small">{{ 'account.reports.withdrawConfirm' | transloco }}</span>
                  <button type="button" class="btn btn-small btn-danger" (click)="withdraw(r)">
                    {{ 'account.reports.withdraw' | transloco }}
                  </button>
                  <button type="button" class="btn btn-small" (click)="confirming.set(null)">
                    {{ 'common.cancel' | transloco }}
                  </button>
                </div>
              } @else {
                <button type="button" class="btn-link small" (click)="confirming.set(r.id!)">
                  {{ 'account.reports.withdraw' | transloco }}
                </button>
              }
            }
          </li>
        }
      </ul>
      @if (items().length < total()) {
        <button type="button" class="btn btn-small" [disabled]="loading()" (click)="loadMore()">
          {{ 'account.reports.more' | transloco }}
        </button>
      }
    </section>
  `,
  styles: `
    .reports {
      list-style: none;
      margin: 0 0 12px;
      padding: 0;
    }
    .reports li {
      padding-block: 12px;
      border-block-end: 1px solid var(--border);
    }
    .reports li:last-child {
      border-block-end: none;
    }
    .report-main {
      display: flex;
      justify-content: space-between;
      gap: 8px;
    }
    .description {
      margin: 6px 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
})
export class MyReports {
  private readonly api = inject(AccountApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  protected readonly items = signal<OwnReport[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly loaded = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly confirming = signal<string | null>(null);
  private page = 0;

  constructor() {
    this.load(0);
  }

  protected loadMore(): void {
    this.load(this.page + 1);
  }

  protected withdraw(report: OwnReport): void {
    this.api.withdraw(report.id!).subscribe({
      next: () => {
        this.confirming.set(null);
        this.items.update((list) => list.map((r) => (r.id === report.id ? { ...r, status: 'WITHDRAWN', withdrawable: false } : r)));
      },
      error: (e: unknown) => this.error.set(e),
    });
  }

  private load(page: number): void {
    this.loading.set(true);
    this.api.myReports(page, PAGE_SIZE).subscribe({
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
