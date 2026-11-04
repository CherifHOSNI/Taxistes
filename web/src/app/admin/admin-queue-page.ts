import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { AdminApi } from './admin-api';
import { ClientPlatform, ModerationStats, Queue, QueueItem } from './staff-session';

const PAGE_SIZE = 25;
const QUEUES: Queue[] = ['PENDING', 'FLAGGED', 'EVIDENCE', 'HIDDEN', 'ALL'];
const PLATFORMS: ClientPlatform[] = ['WEB', 'ANDROID', 'IOS'];

@Component({
  selector: 'app-admin-queue-page',
  imports: [DatePipe, FormsModule, RouterLink, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="segmented" role="tablist">
        @for (q of queues; track q) {
          <label>
            <input type="radio" name="queue" [value]="q" [checked]="queue() === q" (change)="select(q)" />
            <span>
              {{ 'admin.queue.' + q | transloco }}
              @if (count(q); as n) { <span class="badge">{{ n }}</span> }
            </span>
          </label>
        }
      </div>
      <div class="row filters">
        <label class="small" for="platform">{{ 'admin.queue.platform' | transloco }}</label>
        <select id="platform" class="narrow" [ngModel]="platform()" (ngModelChange)="platform.set($event); load(0)">
          <option [ngValue]="null">{{ 'admin.queue.allPlatforms' | transloco }}</option>
          @for (p of platforms; track p) {
            <option [ngValue]="p">{{ 'platform.' + p | transloco }}</option>
          }
        </select>
        <button type="button" class="btn btn-small" (click)="load(page())">{{ 'admin.queue.refresh' | transloco }}</button>
      </div>

      <app-error [error]="error()" />
      @if (loaded() && items().length === 0) {
        <p class="card muted">{{ 'admin.queue.empty' | transloco }}</p>
      }
      <ul class="items">
        @for (r of items(); track r.id) {
          <li>
            <a class="card item" [routerLink]="['/admin/reports', r.id]">
              <div class="row">
                <strong>{{ ref.typeLabel(r.incidentType!) }}</strong>
                <span class="chip" [class]="'chip-' + r.status">{{ 'status.' + r.status | transloco }}</span>
                @if (r.openFlags) {
                  <span class="chip chip-HIDDEN">{{ 'admin.queue.flags' | transloco: { n: r.openFlags } }}</span>
                }
                @if (r.pendingEvidence) {
                  <span class="chip chip-PENDING">{{ 'admin.queue.evidence' | transloco: { n: r.pendingEvidence } }}</span>
                }
                <span class="spacer"></span>
                <span class="small muted">{{ r.createdAt | date: 'short' : undefined : lang() }}</span>
              </div>
              @if (r.excerpt) {
                <p class="excerpt">« {{ r.excerpt }} »</p>
              }
              <p class="small muted">
                {{ r.platform ? ('platform.' + r.platform | transloco) : '?' }}
                · {{ 'admin.attestation.' + (r.attestation ?? 'NONE') | transloco }}
                @if (r.governorate?.name) { · {{ r.governorate!.name }} }
                @if (r.rawPlate || r.rawTaxiNumber) { · <span dir="ltr">{{ r.rawPlate ?? r.rawTaxiNumber }}</span> }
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
    .excerpt {
      margin: 6px 0;
      overflow-wrap: anywhere;
    }
    .spacer {
      flex: 1;
    }
    .badge {
      display: inline-block;
      min-width: 1.5em;
      padding: 0 6px;
      margin-inline-start: 4px;
      border-radius: 999px;
      background: var(--taxi);
      color: var(--ink);
      font-size: 0.8rem;
      text-align: center;
    }
  `,
})
export class AdminQueuePage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  protected readonly queues = QUEUES;
  protected readonly platforms = PLATFORMS;
  protected readonly pageSize = PAGE_SIZE;
  protected readonly queue = signal<Queue>('PENDING');
  protected readonly platform = signal<ClientPlatform | null>(null);
  protected readonly page = signal(0);
  protected readonly items = signal<QueueItem[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly error = signal<unknown>(null);
  protected readonly stats = signal<ModerationStats | null>(null);

  ngOnInit(): void {
    this.load(0);
  }

  protected select(queue: Queue): void {
    this.queue.set(queue);
    this.load(0);
  }

  protected count(queue: Queue): number | null {
    const s = this.stats();
    if (!s) return null;
    return { PENDING: s.pending, FLAGGED: s.flagged, EVIDENCE: s.evidence, HIDDEN: s.hidden, ALL: null }[queue] ?? null;
  }

  protected pages(): number {
    return Math.ceil(this.total() / PAGE_SIZE);
  }

  protected load(page: number): void {
    this.error.set(null);
    this.api.queue(this.queue(), page, PAGE_SIZE, this.platform()).subscribe({
      next: (p) => {
        this.items.set(p.items ?? []);
        this.total.set(p.totalElements ?? 0);
        this.page.set(page);
        this.loaded.set(true);
      },
      error: (e: unknown) => this.error.set(e),
    });
    this.api.stats().subscribe({ next: (s) => this.stats.set(s), error: () => undefined });
  }
}
