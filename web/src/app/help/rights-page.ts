import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { API, Rights } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';

/**
 * General information on a passenger's rights, served by the backend so it can be corrected without a
 * release. 404 means the text still awaits legal review (production); the service worker keeps the last copy.
 */
@Component({
  selector: 'app-rights-page',
  imports: [DatePipe, RouterLink, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      @if (rights.hasValue()) {
        @let r = rights.value()!;
        <h1>{{ r.title }}</h1>
        @if (r.provisional) {
          <p class="alert alert-warning" role="note">{{ 'rights.provisional' | transloco }}</p>
        }
        <p class="lead">{{ r.intro }}</p>
        @for (section of r.sections; track section.id) {
          <section class="card" [attr.aria-labelledby]="'rights-' + section.id">
            <h2 [id]="'rights-' + section.id">{{ section.title }}</h2>
            @for (paragraph of section.paragraphs; track $index) {
              <p>{{ paragraph }}</p>
            }
          </section>
        }
        <p class="small muted">{{ 'rights.updated' | transloco: { date: (r.updatedOn | date: 'longDate' : undefined : lang()) } }}</p>
      } @else if (unavailable()) {
        <h1>{{ 'rights.title' | transloco }}</h1>
        <p class="alert">{{ 'rights.unavailable' | transloco }}</p>
      } @else if (rights.error()) {
        <h1>{{ 'rights.title' | transloco }}</h1>
        <app-error [error]="rights.error()" />
        <button type="button" class="btn" (click)="rights.reload()">{{ 'common.retry' | transloco }}</button>
      } @else {
        <h1>{{ 'rights.title' | transloco }}</h1>
        <p class="muted">{{ 'common.loading' | transloco }}</p>
      }
      <p><a routerLink="/emergency">{{ 'rights.toEmergency' | transloco }}</a></p>
    </div>
  `,
  styles: `
    section p {
      margin: 0;
    }
    section p + p {
      margin-top: 8px;
    }
    section h2 {
      margin-top: 0;
    }
  `,
})
export class RightsPage {
  protected readonly lang = inject(LanguageService).current;

  protected readonly rights = httpResource<Rights>(() => ({
    url: `${API}/rights`,
    headers: { 'Accept-Language': this.lang() },
  }));

  protected readonly unavailable = computed(() => {
    const error = this.rights.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });
}
