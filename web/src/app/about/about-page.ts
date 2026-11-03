import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Icon, IconName } from '../shared/icon';

/** Privacy commitments, in the words of `docs/privacy-design.md`. */
@Component({
  selector: 'app-about-page',
  imports: [RouterLink, TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <h1>{{ 'about.title' | transloco }}</h1>
      <p class="lead">{{ 'about.lead' | transloco }}</p>

      @for (item of commitments; track item.key) {
        <section class="card commitment">
          <app-icon [name]="item.icon" [size]="24" />
          <div>
            <h2>{{ 'about.' + item.key + '.title' | transloco }}</h2>
            <p>{{ 'about.' + item.key + '.body' | transloco }}</p>
          </div>
        </section>
      }

      <section class="card">
        <h2>{{ 'about.rights.title' | transloco }}</h2>
        <p>{{ 'about.rights.body' | transloco }}</p>
        <p><a routerLink="/rights">{{ 'about.rights.passenger' | transloco }}</a></p>
      </section>

      <section class="card small muted">
        <h2>{{ 'about.credits.title' | transloco }}</h2>
        <p>{{ 'about.credits.body' | transloco }}</p>
        <p>
          <a href="https://www.openstreetmap.org/copyright" rel="noopener">© OpenStreetMap</a> ·
          <a href="https://www.geoboundaries.org" rel="noopener">geoBoundaries</a> ·
          <a href="https://maplibre.org" rel="noopener">MapLibre</a>
        </p>
      </section>
    </div>
  `,
  styles: `
    .commitment {
      display: flex;
      gap: 16px;
      align-items: flex-start;
    }
    .commitment app-icon {
      color: var(--taxi-strong);
      margin-block-start: 2px;
    }
    .commitment p {
      margin: 0;
    }
  `,
})
export class AboutPage {
  protected readonly commitments: { key: string; icon: IconName }[] = [
    { key: 'anonymous', icon: 'shield' },
    { key: 'location', icon: 'pin' },
    { key: 'noTrackers', icon: 'info' },
    { key: 'vehicle', icon: 'search' },
    { key: 'moderation', icon: 'report' },
  ];
}
