import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Session } from '../account/session';
import { API, FlagReason, PublicApi, ReportCard } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { ReferenceData, typeColor } from '../core/reference-data';
import { PlateView } from '../shared/plate-view';
import { ReliabilityBadge } from '../shared/reliability-badge';
import { Turnstile } from '../shared/turnstile';

const FLAG_REASONS: FlagReason[] = ['FALSE_INFORMATION', 'PERSONAL_DATA', 'OFFENSIVE', 'SPAM', 'OTHER'];
const COMMENT_MAX = 500;

/** Public card: type, date, area (never a quartier), coarse position, the author's pseudonym. Never free text. */
@Component({
  selector: 'app-report-card-page',
  imports: [DatePipe, FormsModule, RouterLink, TranslocoPipe, ErrorMessage, PlateView, ReliabilityBadge, Turnstile],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <a routerLink="/map" class="small">← {{ 'common.backToMap' | transloco }}</a>
      @if (report.hasValue()) {
        @let r = report.value()!;
        <article class="card">
          <p class="row">
            <span class="dot" [style.background]="typeColor(ref.type(r.incidentType))"></span>
            @if (ref.type(r.incidentType)?.polarity === 'POSITIVE') {
              <span class="muted small">{{ 'card.positive' | transloco }}</span>
            } @else {
              <span class="muted small">{{ 'card.severity' | transloco: { level: ref.type(r.incidentType)?.severity ?? '?' } }}</span>
            }
            <app-reliability-badge [level]="r.reliability" />
          </p>
          <h1>{{ ref.typeLabel(r.incidentType) }}</h1>
          @if (ref.type(r.incidentType)?.description) {
            <p class="muted">{{ ref.type(r.incidentType)!.description }}</p>
          }
          <dl class="facts">
            <dt>{{ 'vehicle.label' | transloco }}</dt>
            <dd>{{ 'vehicle.' + (r.vehicleKind ?? 'TAXI') | transloco }}</dd>
            @if (r.taxi?.plate) {
              <dt>{{ 'taxi.plate' | transloco }}</dt>
              <dd data-testid="card-plate"><app-plate [plate]="r.taxi!.plate!" [lang]="lang()" /></dd>
            }
            @if (r.taxi?.taxiNumber) {
              <dt>{{ 'taxi.number' | transloco }}</dt>
              <dd data-testid="card-number"><bdi>{{ r.taxi!.taxiNumber }}</bdi></dd>
            }
            <dt>{{ 'card.when' | transloco }}</dt>
            <dd>{{ r.occurredAt | date: 'medium' : undefined : lang() }}</dd>
            <dt>{{ 'card.where' | transloco }}</dt>
            <dd>
              {{ r.area?.name ?? ('card.unknownPlace' | transloco) }}
              @if (r.governorate?.name && r.area?.level !== 'GOVERNORATE' && r.governorate?.name !== r.area?.name) { · {{ r.governorate!.name }} }
            </dd>
            <dt>{{ 'card.author' | transloco }}</dt>
            <dd>{{ r.author ?? ('card.anonymous' | transloco) }}</dd>
            <dt>{{ 'card.precision' | transloco }}</dt>
            <dd>{{ 'locationMode.' + r.locationMode | transloco }}</dd>
            <dt>{{ 'card.reliability' | transloco }}</dt>
            <dd>{{ 'reliability.' + r.reliability | transloco }} · <span class="muted small">{{ 'reliability.hint' | transloco }}</span></dd>
          </dl>
          @if (r.taxi; as taxi) {
            <p>
              <a class="btn" routerLink="/taxi" [queryParams]="taxi.plate ? { plate: taxi.plate } : { number: taxi.taxiNumber }"
                data-testid="card-open-taxi">{{ 'card.openTaxi' | transloco }}</a>
            </p>
          }
          <p class="alert small">{{ 'card.privacy' | transloco }}</p>
          @if (statsArea(r); as area) {
            <p class="small">
              <a routerLink="/stats" [queryParams]="{ area: area.code }">{{ 'stats.forArea' | transloco: { name: area.name } }}</a>
            </p>
          }
        </article>

        <section class="card flag">
          @if (flagged()) {
            <p class="alert alert-success" role="status">{{ 'flag.done' | transloco }}</p>
          } @else if (!session.signedIn()) {
            <p class="small muted">
              {{ 'flag.needAccount' | transloco }} <a routerLink="/account">{{ 'flag.toAccount' | transloco }}</a>
            </p>
          } @else if (!flagOpen()) {
            <button type="button" class="btn-link" (click)="flagOpen.set(true)">{{ 'flag.open' | transloco }}</button>
          } @else {
            <form novalidate (submit)="$event.preventDefault(); sendFlag()">
              <fieldset>
                <legend>{{ 'flag.title' | transloco }}</legend>
                @for (r of reasons; track r) {
                  <label class="choice">
                    <input type="radio" name="reason" [value]="r" [ngModel]="reason()" (ngModelChange)="reason.set($event)" />
                    {{ 'flag.reason.' + r | transloco }}
                  </label>
                }
              </fieldset>
              <div class="field">
                <label for="flag-comment">
                  {{ 'flag.comment' | transloco }} <span class="muted">({{ 'common.optional' | transloco }})</span>
                </label>
                <textarea id="flag-comment" rows="3" [maxlength]="commentMax" name="comment" [ngModel]="comment()"
                  (ngModelChange)="comment.set($event)"></textarea>
              </div>
              <p class="small muted">{{ 'flag.hint' | transloco }}</p>
              <app-turnstile [(token)]="captcha" />
              <app-error [error]="flagError()" />
              @if (flagTried() && (!reason() || needsCaptcha())) {
                <p class="field-error" role="alert">
                  {{ (!reason() ? 'flag.pickReason' : 'common.captcha') | transloco }}
                </p>
              }
              <div class="row">
                <button type="submit" class="btn btn-primary" [disabled]="flagSending()">{{ 'flag.send' | transloco }}</button>
                <button type="button" class="btn" (click)="flagOpen.set(false)">{{ 'common.cancel' | transloco }}</button>
              </div>
            </form>
          }
        </section>
      } @else if (report.error()) {
        <app-error [error]="report.error()" />
      } @else {
        <p class="muted">{{ 'common.loading' | transloco }}</p>
      }
    </div>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 16px;
      margin: 16px 0;
    }
    dt {
      color: var(--muted);
    }
    dd {
      margin: 0;
      font-weight: 500;
    }
    .flag {
      margin-top: 16px;
    }
    fieldset {
      border: 0;
      padding: 0;
      margin: 0 0 12px;
    }
    legend {
      font-weight: 600;
      margin-bottom: 8px;
    }
    .choice {
      display: flex;
      gap: 8px;
      align-items: center;
      padding: 4px 0;
    }
  `,
})
export class ReportCardPage {
  readonly id = input.required<string>();
  protected readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;
  protected readonly typeColor = typeColor;

  /** The card's finest area the statistics go down to (a quartier's municipality is not on the card). */
  protected statsArea(r: ReportCard): { code: string; name: string } | null {
    const area = r.area?.level === 'NEIGHBOURHOOD' || r.area?.level === 'SECTOR' ? r.governorate : r.area ?? r.governorate;
    return area?.code && area.name ? { code: area.code, name: area.name } : null;
  }

  protected readonly report = httpResource<ReportCard>(() => ({
    url: `${API}/reports/${encodeURIComponent(this.id())}`,
    headers: { 'Accept-Language': this.lang() },
  }));

  // Flagging: signed-in users only (plan §9.12); moderators see the reason and comment.
  protected readonly session = inject(Session);
  private readonly api = inject(PublicApi);
  private readonly turnstile = viewChild(Turnstile);
  protected readonly reasons = FLAG_REASONS;
  protected readonly commentMax = COMMENT_MAX;
  protected readonly flagOpen = signal(false);
  protected readonly reason = signal<FlagReason | null>(null);
  protected readonly comment = signal('');
  protected readonly captcha = signal<string | null>(null);
  protected readonly flagTried = signal(false);
  protected readonly flagSending = signal(false);
  protected readonly flagError = signal<unknown>(null);
  protected readonly flagged = signal(false);

  protected needsCaptcha(): boolean {
    return !!this.turnstile()?.enabled && !this.captcha();
  }

  protected sendFlag(): void {
    this.flagTried.set(true);
    const reason = this.reason();
    if (!reason || this.needsCaptcha() || this.flagSending()) return;
    this.flagSending.set(true);
    this.flagError.set(null);
    const comment = this.comment().trim();
    this.api.flagReport(this.id(), comment ? { reason, comment } : { reason }, this.captcha()).subscribe({
      next: () => {
        this.flagSending.set(false);
        this.flagged.set(true);
      },
      error: (e: unknown) => {
        this.flagSending.set(false);
        this.flagError.set(e);
        this.turnstile()?.reset();
      },
    });
  }
}
