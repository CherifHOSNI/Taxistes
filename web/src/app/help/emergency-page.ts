import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Icon } from '../shared/icon';

/** Tunisian emergency services. Kept in the bundle, not fetched, so the page works offline. */
export const EMERGENCY_NUMBERS = [
  { key: 'police', number: '197' },
  { key: 'nationalGuard', number: '193' },
  { key: 'samu', number: '190' },
  { key: 'civilProtection', number: '198' },
] as const;

/** One tap opens the phone's dialer with the number filled in; the call itself stays the user's choice. */
@Component({
  selector: 'app-emergency-page',
  imports: [RouterLink, TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <h1>{{ 'emergency.title' | transloco }}</h1>
      <p class="lead">{{ 'emergency.lead' | transloco }}</p>

      <ul class="numbers">
        @for (service of numbers; track service.key) {
          <li>
            <a class="number card" [href]="'tel:' + service.number">
              <span class="digits" dir="ltr">{{ service.number }}</span>
              <span class="what">
                <strong>{{ 'emergency.' + service.key + '.name' | transloco }}</strong>
                <span class="small muted">{{ 'emergency.' + service.key + '.when' | transloco }}</span>
              </span>
              <app-icon name="phone" [size]="24" />
            </a>
          </li>
        }
      </ul>
      <p class="small muted">{{ 'emergency.offline' | transloco }}</p>

      <section class="card">
        <h2>{{ 'emergency.safety.title' | transloco }}</h2>
        <ul class="tips">
          <li>{{ 'emergency.safety.getOut' | transloco }}</li>
          <li>{{ 'emergency.safety.note' | transloco }}</li>
          <li>{{ 'emergency.safety.share' | transloco }}</li>
        </ul>
      </section>

      <div class="row">
        <a class="btn" routerLink="/rights"><app-icon name="book" />{{ 'emergency.toRights' | transloco }}</a>
        <a class="btn" routerLink="/report"><app-icon name="report" />{{ 'emergency.toReport' | transloco }}</a>
      </div>
    </div>
  `,
  styles: `
    .numbers {
      list-style: none;
      padding: 0;
      margin: 0 0 8px;
      display: grid;
      gap: 12px;
    }
    .number {
      display: flex;
      align-items: center;
      gap: 16px;
      text-decoration: none;
      color: inherit;
      margin: 0;
      border-inline-start: 6px solid var(--danger);
    }
    .number:hover,
    .number:focus-visible {
      border-color: var(--danger);
      background: color-mix(in srgb, var(--danger) 6%, var(--surface));
    }
    .digits {
      min-width: 3.2ch;
      font-size: 2rem;
      font-weight: 800;
      color: var(--danger);
      font-variant-numeric: tabular-nums;
    }
    .what {
      display: flex;
      flex-direction: column;
      gap: 2px;
      flex: 1;
    }
    .number app-icon {
      color: var(--danger);
    }
    .tips {
      margin: 0;
      padding-inline-start: 20px;
    }
    .tips li + li {
      margin-top: 6px;
    }
    .row {
      margin-top: 16px;
      flex-wrap: wrap;
    }
  `,
})
export class EmergencyPage {
  protected readonly numbers = EMERGENCY_NUMBERS;
}
