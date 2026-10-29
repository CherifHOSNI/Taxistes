import { Component, computed, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { problemOf } from './problem';

/** Shows an API error: the server's localised `detail`, or a generic translated message. */
@Component({
  selector: 'app-error',
  imports: [TranslocoPipe],
  template: `
    @if (message(); as m) {
      <p class="alert alert-error" role="alert">{{ m.detail ?? (m.key! | transloco) }}</p>
    }
  `,
})
export class ErrorMessage {
  readonly error = input<unknown>();
  protected readonly message = computed(() => {
    const error = this.error();
    return error == null ? null : problemOf(error);
  });
}
