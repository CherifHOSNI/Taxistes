import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { StaffSession } from './staff-session';

@Component({
  selector: 'app-admin-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="admin-bar">
      <strong>{{ (session.isModerator() ? 'admin.title' : 'admin.titleVerified') | transloco }}</strong>
      <nav class="row" [attr.aria-label]="'admin.title' | transloco">
        @if (session.isModerator()) {
          <a routerLink="/admin" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">
            {{ 'admin.nav.queue' | transloco }}
          </a>
        }
        <a routerLink="/admin/evidence" routerLinkActive="active">{{ 'admin.nav.evidence' | transloco }}</a>
        @if (session.isAdmin()) {
          <a routerLink="/admin/staff" routerLinkActive="active">{{ 'admin.nav.staff' | transloco }}</a>
        }
      </nav>
      <span class="spacer"></span>
      <span class="small muted" dir="ltr">{{ session.staff()?.email }}</span>
      <button type="button" class="btn btn-small" (click)="logout()">{{ 'admin.nav.logout' | transloco }}</button>
    </div>
    <router-outlet />
  `,
  styles: `
    .admin-bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      padding: 10px 20px;
      background: var(--ink);
      color: #fff;
    }
    .admin-bar a {
      color: #fff;
      text-decoration: none;
      padding: 4px 8px;
      border-radius: 6px;
    }
    .admin-bar a.active {
      background: rgb(255 255 255 / 15%);
    }
    .admin-bar .muted {
      color: rgb(255 255 255 / 70%);
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class AdminShell {
  protected readonly session = inject(StaffSession);
  private readonly router = inject(Router);

  protected logout(): void {
    this.session.logout();
    void this.router.navigate(['/admin/login']);
  }
}
