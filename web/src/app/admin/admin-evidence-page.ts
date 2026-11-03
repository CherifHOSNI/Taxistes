import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { AdminApi } from './admin-api';
import { VerifiedReport } from './staff-session';

const PAGE_SIZE = 25;

/** Published reports with accepted evidence: the home of a verified profile. */
@Component({
  selector: 'app-admin-evidence-page',
  imports: [DatePipe, FormsModule, RouterLink, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <h1>{{ 'admin.evidence.title' | transloco }}</h1>
      <p class="muted">{{ 'admin.evidence.lead' | transloco }}</p>
      <form class="row filters" role="search" (submit)="$event.preventDefault(); load(0)">
        <label class="small" for="plate">{{ 'admin.evidence.plate' | transloco }}</label>
        <input id="plate" name="plate" class="ltr-input narrow" dir="ltr" [ngModel]="plate()" (ngModelChange)="plate.set($event)" />
        <button type="submit" class="btn btn-small">{{ 'admin.evidence.search' | transloco }}</button>
      </form>

      <app-error [error]="error()" />
      @if (loaded() && items().length === 0) {
        <p class="card muted">{{ 'admin.evidence.empty' | transloco }}</p>
      }
      <ul class="items">
        @for (r of items(); track r.id) {
          <li>
            <a class="card item" [routerLink]="['/admin/evidence', r.id]">
              <div class="row">
                <strong>{{ ref.typeLabel(r.incidentType!) }}</strong>
                <span class="chip">{{ 'admin.evidence.files' | transloco: { n: r.evidence?.length ?? 0 } }}</span>
                <span class="spacer"></span>
                <span class="small muted">{{ r.occurredAt | date: 'short' : undefined : lang() }}</span>
              </div>
              <p class="small muted">
                @if (r.taxi?.plate || r.rawPlate) { <span dir="ltr">{{ r.taxi?.plate ?? r.rawPlate }}</span> · }
                {{ r.area?.name ?? r.governorate?.name ?? '—' }}
              </p>
            </a>
          </li>
        }
      </ul>
      @if (total() > pageSize) {
        <div class="row">
          <button type="button" class="btn btn-small" [disabled]="page() === 0" (click)="load(page() - 1)">←</button>
          <span class="small">{{ page() + 1 }} / {{ pages() }}</span>
          <button type="button" class="btn btn-small" [disabled]="page() + 1 >= pages()" (click)="load(page() + 1)">→</button>
        </div>
      }
    </div>
  `,
  styles: `
    .filters {
      margin: 12px 0 16px;
    }
    .narrow {
      width: auto;
      max-width: 14em;
    }
    .items {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .item {
      display: block;
      text-decoration: none;
      margin-block-end: 10px;
      padding: 14px 16px;
    }
    .item:hover {
      border-color: var(--taxi-strong);
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class AdminEvidencePage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  protected readonly pageSize = PAGE_SIZE;
  protected readonly plate = signal('');
  protected readonly page = signal(0);
  protected readonly items = signal<VerifiedReport[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly error = signal<unknown>(null);

  ngOnInit(): void {
    this.load(0);
  }

  protected pages(): number {
    return Math.ceil(this.total() / PAGE_SIZE);
  }

  protected load(page: number): void {
    this.error.set(null);
    this.api.evidenceReports(this.plate(), page, PAGE_SIZE).subscribe({
      next: (p) => {
        this.items.set(p.items ?? []);
        this.total.set(p.totalItems ?? 0);
        this.page.set(page);
        this.loaded.set(true);
      },
      error: (e: unknown) => this.error.set(e),
    });
  }
}
