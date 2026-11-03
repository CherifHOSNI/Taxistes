import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { LanguageService } from '../core/language';
import { ReferenceData } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { PlateView } from '../shared/plate-view';
import { qrPath, taxiQrUrl } from './taxi-qr';

/**
 * A sheet to print and stick inside a taxi (Phase 11). Anyone can make one: the code only opens the taxi's
 * public page, where the passenger checks the plate before reporting or praising.
 */
@Component({
  selector: 'app-taxi-qr-page',
  imports: [RouterLink, TranslocoPipe, Icon, PlateView],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <h1>{{ 'taxi.qr.title' | transloco }}</h1>
      @if (url(); as url) {
        <p class="lead">{{ 'taxi.qr.lead' | transloco }}</p>
        <div class="actions">
          <button type="button" class="btn btn-dark" (click)="print()">
            <app-icon name="download" [size]="18" />{{ 'taxi.qr.print' | transloco }}
          </button>
          <a class="btn" routerLink="/taxi" [queryParams]="lookupParams()">{{ 'taxi.qr.back' | transloco }}</a>
        </div>

        <section class="card sheet print-qr">
          <p class="sheet-brand">Taxistes</p>
          <h2>{{ 'taxi.qr.sheetTitle' | transloco }}</h2>
          @let code = qr();
          <svg class="code" role="img" [attr.viewBox]="'0 0 ' + code.size + ' ' + code.size"
            [attr.aria-label]="'taxi.qr.alt' | transloco: { taxi: plate() || number() }" shape-rendering="crispEdges">
            <rect [attr.width]="code.size" [attr.height]="code.size" fill="#fff" />
            <path [attr.d]="code.d" fill="#000" />
          </svg>
          @if (plate()) {
            <app-plate class="plate" [plate]="plate()!" [lang]="lang()" />
          } @else {
            <p class="plate">{{ 'taxi.numberShort' | transloco: { number: number() } }} · {{ governorateName() }}</p>
          }
          <p>{{ 'taxi.qr.sheetBody' | transloco }}</p>
          <p class="url" dir="ltr">{{ url }}</p>
        </section>
      } @else {
        <p class="alert">{{ 'taxi.qr.missing' | transloco }}</p>
      }
    </div>
  `,
  styles: `
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-block: 1rem;
    }
    .sheet {
      max-width: 26rem;
      margin-inline: auto;
      text-align: center;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 0.5rem;
    }
    .sheet-brand {
      font-weight: 800;
      font-size: 1.4rem;
      margin: 0;
    }
    .sheet h2 {
      margin: 0;
    }
    .code {
      width: min(18rem, 100%);
      height: auto;
    }
    .plate {
      font-size: 1.3rem;
      font-weight: 700;
    }
    .url {
      font-size: 0.75rem;
      color: var(--muted);
      word-break: break-all;
    }
  `,
})
export class TaxiQrPage {
  /** Query parameters, bound by the router. */
  readonly plate = input<string>();
  readonly number = input<string>();
  readonly governorate = input<string>();

  private readonly document = inject(DOCUMENT);
  private readonly ref = inject(ReferenceData);
  protected readonly lang = inject(LanguageService).current;

  /** A number only names a taxi inside its governorate. */
  protected readonly url = computed(() =>
    this.plate() || (this.number() && this.governorate())
      ? taxiQrUrl(this.document.location.origin, {
          plate: this.plate(),
          number: this.number(),
          governorate: this.governorate(),
        })
      : null,
  );
  protected readonly qr = computed(() => qrPath(this.url() ?? ''));
  protected readonly governorateName = computed(
    () => this.ref.governorates.value()?.find((g) => g.code === this.governorate())?.name ?? this.governorate(),
  );

  protected lookupParams(): Record<string, string | undefined> {
    return this.plate() ? { plate: this.plate() } : { number: this.number(), governorate: this.governorate() };
  }

  protected print(): void {
    this.document.defaultView?.print();
  }
}
