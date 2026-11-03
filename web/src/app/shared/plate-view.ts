import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

import { formatPlate } from './plate';

/**
 * A plate as painted on the car. Each part is isolated: inside one run, the digits after "تونس" would join the
 * Arabic text and swap sides. Arabic lays the parts out right to left ("0222 تونس 944", series on the right, as on
 * the plate); the other languages left to right ("944 TU 0222").
 */
@Component({
  selector: 'app-plate',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.dir]': "lang() === 'ar-TN' ? 'rtl' : 'ltr'" },
  template: `@for (part of parts(); track $index) {<bdi>{{ part }}</bdi>{{ $last ? '' : ' ' }}}`,
})
export class PlateView {
  /** Normalised (`123TU4567`); any other format is shown as stored. */
  readonly plate = input.required<string>();
  readonly lang = input.required<string>();
  protected readonly parts = computed(() => formatPlate(this.plate(), this.lang()).split(' '));
}
