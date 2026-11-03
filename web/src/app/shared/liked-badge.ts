import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { Icon } from './icon';

/** "Liked by passengers" (Phase 11); the rule behind it is in the tooltip and read out after the label. */
@Component({
  selector: 'app-liked-badge',
  imports: [TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="liked-badge" [title]="'taxi.liked.hint' | transloco">
      <app-icon name="heart" [size]="16" />{{ 'taxi.liked.label' | transloco }}
      <span class="visually-hidden">: {{ 'taxi.liked.hint' | transloco }}</span>
    </span>
  `,
  styles: `
    .liked-badge {
      display: inline-flex;
      align-items: center;
      gap: 0.3rem;
      padding: 0.15rem 0.6rem;
      border-radius: 999px;
      background: color-mix(in srgb, var(--good) 12%, white);
      color: var(--good);
      font-size: 0.85rem;
      font-weight: 600;
      white-space: nowrap;
    }
  `,
})
export class LikedBadge {}
