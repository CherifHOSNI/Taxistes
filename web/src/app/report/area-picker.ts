import { ChangeDetectionStrategy, Component, DestroyRef, inject, model, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TranslocoPipe } from '@jsverse/transloco';
import { Subject, catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';

import { AreaItem, PublicApi } from '../api/api';
import { LanguageService } from '../core/language';

const MIN_QUERY = 2;

/**
 * Search a délégation, municipalité or quartier by name (any of the three languages). Nothing about
 * the reporter's position is sent: only the text they type.
 */
@Component({
  selector: 'app-area-picker',
  imports: [TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (area(); as picked) {
      <div class="picked">
        <span>
          <strong>{{ picked.name }}</strong>
          <span class="muted small"> · {{ 'level.' + picked.level | transloco }}@if (picked.parent) { · {{ picked.parent.name }} }</span>
        </span>
        <button type="button" class="btn btn-small" (click)="clear()">{{ 'report.where.changeArea' | transloco }}</button>
      </div>
    } @else {
      <input id="area-search" type="search" autocomplete="off" role="combobox" aria-autocomplete="list"
        aria-controls="area-results" [attr.aria-expanded]="results().length > 0"
        [placeholder]="'report.where.areaPlaceholder' | transloco" [value]="query()"
        (input)="onInput($any($event.target).value)" />
      @if (results().length) {
        <ul id="area-results" class="results" role="listbox">
          @for (a of results(); track a.code) {
            <li role="option" aria-selected="false">
              <button type="button" (click)="pick(a)">
                <strong>{{ a.name }}</strong>
                <span class="muted small">{{ 'level.' + a.level | transloco }}@if (a.parent) { · {{ a.parent.name }} }</span>
              </button>
            </li>
          }
        </ul>
      } @else if (searched() && query().trim().length >= minQuery) {
        <p class="muted small">{{ 'report.where.areaNone' | transloco }}</p>
      }
    }
  `,
  styles: `
    .picked { display: flex; align-items: center; justify-content: space-between; gap: 12px;
      padding: 10px 12px; border: 1px solid var(--border); border-radius: var(--radius-control); }
    .results { list-style: none; margin: 6px 0 0; padding: 0; border: 1px solid var(--border);
      border-radius: var(--radius-control); overflow: hidden; }
    .results li + li { border-top: 1px solid var(--border); }
    .results button { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; width: 100%;
      padding: 10px 12px; border: 0; background: none; font: inherit; text-align: start; cursor: pointer; }
    .results button:hover, .results button:focus-visible { background: color-mix(in srgb, var(--taxi) 12%, white); }
  `,
})
export class AreaPicker {
  private readonly api = inject(PublicApi);
  private readonly lang = inject(LanguageService).current;

  readonly area = model<AreaItem | null>(null);

  protected readonly minQuery = MIN_QUERY;
  protected readonly query = signal('');
  protected readonly results = signal<AreaItem[]>([]);
  protected readonly searched = signal(false);
  private readonly input$ = new Subject<string>();

  constructor() {
    this.input$
      .pipe(
        debounceTime(200),
        distinctUntilChanged(),
        switchMap((q) =>
          q.trim().length < MIN_QUERY ? of([]) : this.api.searchAreas(q.trim(), this.lang()).pipe(catchError(() => of([]))),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((found) => {
        // governorates are picked too: "somewhere in Sfax" is a valid answer
        this.results.set(found);
        this.searched.set(true);
      });
  }

  protected onInput(value: string): void {
    this.query.set(value);
    this.input$.next(value);
  }

  protected pick(area: AreaItem): void {
    this.area.set(area);
    this.results.set([]);
  }

  protected clear(): void {
    this.area.set(null);
    this.query.set('');
    this.searched.set(false);
  }
}
