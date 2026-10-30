import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { Reliability } from '../api/api';

/** "Low / Medium / High reliability" chip of a report (view `report_reliability` on the server). */
@Component({
  selector: 'app-reliability-badge',
  imports: [TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (level(); as l) {
      <span class="chip reliability" [class]="'reliability-' + l" [attr.title]="'reliability.hint' | transloco">
        {{ 'reliability.' + l | transloco }}
      </span>
    }
  `,
})
export class ReliabilityBadge {
  readonly level = input<Reliability | undefined>();
}
