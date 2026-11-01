import { httpResource } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { API, AreaItem, TimeStats } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { AreaPicker } from '../report/area-picker';

/** Weekday names in the page language, ISO order (Monday first): 2024-01-01 was a Monday. */
export function weekdayNames(lang: string): string[] {
  const format = new Intl.DateTimeFormat(lang === 'ar-TN' ? 'ar-TN' : lang, { weekday: 'long', timeZone: 'UTC' });
  return Array.from({ length: 7 }, (_, i) => format.format(new Date(Date.UTC(2024, 0, 1 + i))));
}

/** Share of the largest shown cell, for the cell's shade; hidden cells stay white. */
export function shade(count: number | null | undefined, max: number): number {
  return count == null || max <= 0 ? 0 : Math.round((count / max) * 55);
}

/**
 * When problems happen in a zone (Phase 10): last 12 months, weekday × 3-hour slot, Tunis time. Zones go down to the
 * municipality and never to a taxi; counts under 5 are withheld by the server.
 */
@Component({
  selector: 'app-stats-page',
  imports: [DatePipe, TranslocoPipe, AreaPicker, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <h1>{{ 'stats.title' | transloco }}</h1>
      <p class="lead">{{ 'stats.lead' | transloco }}</p>

      <section class="card">
        <h2 class="zone-title">{{ 'stats.zone' | transloco }}</h2>
        @if (areaCode()) {
          <div class="picked">
            <strong>{{ stats.value()?.area?.name ?? areaCode() }}</strong>
            <button type="button" class="btn btn-small" (click)="setArea(null)">{{ 'stats.allTunisia' | transloco }}</button>
          </div>
        } @else {
          <p class="muted">{{ 'stats.allTunisiaShown' | transloco }}</p>
          <label for="area-search">{{ 'stats.pickZone' | transloco }}</label>
          <app-area-picker [area]="null" (areaChange)="picked($event)" />
        }
      </section>

      @if (stats.hasValue()) {
        @let s = stats.value()!;
        <p class="muted">
          {{ 'stats.period' | transloco: { total: s.total, from: (s.from | date: 'longDate' : undefined : lang()), to: (s.to | date: 'longDate' : undefined : lang()) } }}
        </p>
        <div class="grid-wrap" tabindex="0" role="region" [attr.aria-label]="'stats.tableLabel' | transloco">
          <table class="grid">
            <caption class="visually-hidden">{{ 'stats.caption' | transloco }}</caption>
            <thead>
              <tr>
                <th scope="col"><span class="visually-hidden">{{ 'stats.day' | transloco }}</span></th>
                @for (start of s.slotStarts; track $index) {
                  <th scope="col" dir="ltr">{{ start }}–{{ start + 3 }}h</th>
                }
                <th scope="col">{{ 'stats.total' | transloco }}</th>
              </tr>
            </thead>
            <tbody>
              @for (day of days(); track $index; let d = $index) {
                <tr>
                  <th scope="row">{{ day }}</th>
                  @for (start of s.slotStarts; track $index; let slot = $index) {
                    @let c = cell(s, d + 1, slot);
                    <td [style.--shade.%]="shadeOf(c)">
                      @if (c == null) {
                        <span aria-hidden="true">&lt;{{ s.minCount }}</span><span class="visually-hidden">{{ 'stats.fewer' | transloco }}</span>
                      } @else {
                        {{ c }}
                      }
                    </td>
                  }
                  <td class="sum">{{ s.byWeekday?.[d]?.count ?? '<' + s.minCount }}</td>
                </tr>
              }
            </tbody>
            <tfoot>
              <tr>
                <th scope="row">{{ 'stats.total' | transloco }}</th>
                @for (slot of s.bySlot; track $index) {
                  <td class="sum">{{ slot.count ?? '<' + s.minCount }}</td>
                }
                <td class="sum">{{ s.total }}</td>
              </tr>
            </tfoot>
          </table>
        </div>
        <p class="small muted">{{ 'stats.legend' | transloco: { min: s.minCount } }}</p>

        @if (s.topTypes?.length) {
          <section class="card">
            <h2>{{ 'stats.topTypes' | transloco }}</h2>
            <ol class="types">
              @for (t of s.topTypes; track t.code) {
                <li>{{ ref.typeLabel(t.code) }} <span class="muted">· {{ t.count }}</span></li>
              }
            </ol>
          </section>
        }
      } @else if (stats.error()) {
        <app-error [error]="stats.error()" />
      } @else {
        <p class="muted">{{ 'common.loading' | transloco }}</p>
      }
    </div>
  `,
  styles: `
    .zone-title {
      margin-top: 0;
      font-size: 1rem;
    }
    .picked {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
    }
    label {
      display: block;
      font-weight: 600;
      margin-bottom: 6px;
    }
    .grid-wrap {
      overflow-x: auto;
      margin: 12px 0 8px;
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius-card);
    }
    .grid {
      border-collapse: collapse;
      width: 100%;
      font-variant-numeric: tabular-nums;
      font-size: 0.9rem;
    }
    .grid th,
    .grid td {
      padding: 8px 6px;
      text-align: center;
      border-bottom: 1px solid var(--border);
      white-space: nowrap;
    }
    .grid th[scope='row'] {
      text-align: start;
      font-weight: 600;
    }
    .grid thead th {
      font-size: 0.8rem;
      color: var(--muted);
      font-weight: 600;
    }
    .grid td {
      background: color-mix(in srgb, var(--danger) var(--shade, 0%), var(--surface));
    }
    .grid .sum {
      font-weight: 600;
      background: var(--bg);
    }
    .types {
      margin: 0;
      padding-inline-start: 22px;
    }
  `,
})
export class StatsPage {
  protected readonly lang = inject(LanguageService).current;
  protected readonly ref = inject(ReferenceData);
  private readonly router = inject(Router);

  protected readonly areaCode = signal<string | null>(inject(ActivatedRoute).snapshot.queryParamMap.get('area'));
  protected readonly days = computed(() => weekdayNames(this.lang()));

  protected readonly stats = httpResource<TimeStats>(() => ({
    url: `${API}/stats/times`,
    params: this.areaCode() ? ({ area: this.areaCode()! } as Record<string, string>) : undefined,
    headers: { 'Accept-Language': this.lang() },
  }));

  private readonly max = computed(() =>
    Math.max(0, ...(this.stats.value()?.cells ?? []).map((c) => c.count ?? 0)),
  );

  constructor() {
    // keep the zone in the address, so the page can be shared or reloaded
    effect(() => {
      const area = this.areaCode();
      void this.router.navigate([], { queryParams: { area }, replaceUrl: true });
    });
  }

  protected cell(s: TimeStats, weekday: number, slot: number): number | null | undefined {
    return s.cells?.find((c) => c.weekday === weekday && c.slot === slot)?.count;
  }

  protected shadeOf(count: number | null | undefined): number {
    return shade(count, this.max());
  }

  /** A quartier is finer than the statistics go: its municipality is used. */
  protected picked(area: AreaItem | null): void {
    if (!area) return;
    this.setArea(area.level === 'NEIGHBOURHOOD' || area.level === 'SECTOR' ? (area.parent?.code ?? null) : (area.code ?? null));
  }

  protected setArea(code: string | null): void {
    this.areaCode.set(code);
  }
}
