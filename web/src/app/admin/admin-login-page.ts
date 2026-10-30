import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { StaffSession } from './staff-session';

@Component({
  selector: 'app-admin-login-page',
  imports: [FormsModule, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <h1>{{ 'admin.login.title' | transloco }}</h1>
      <p class="lead">{{ 'admin.login.lead' | transloco }}</p>
      <form class="card" novalidate (submit)="$event.preventDefault(); submit()">
        <div class="field">
          <label for="staff-email">{{ 'admin.login.email' | transloco }}</label>
          <input id="staff-email" type="email" name="email" autocomplete="username" class="ltr-input" dir="ltr"
            [ngModel]="email()" (ngModelChange)="email.set($event)" />
        </div>
        <div class="field">
          <label for="staff-password">{{ 'admin.login.password' | transloco }}</label>
          <input id="staff-password" type="password" name="password" autocomplete="current-password" dir="ltr"
            [ngModel]="password()" (ngModelChange)="password.set($event)" />
        </div>
        <div class="field">
          <label for="staff-code">{{ 'admin.login.code' | transloco }}</label>
          <input id="staff-code" type="text" name="code" inputmode="numeric" autocomplete="one-time-code"
            maxlength="6" class="ltr-input" dir="ltr" [ngModel]="code()" (ngModelChange)="code.set($event)" />
        </div>
        <app-error [error]="error()" />
        <button type="submit" class="btn btn-primary" [disabled]="busy() || !email() || !password() || !code()">
          {{ 'admin.login.submit' | transloco }}
        </button>
      </form>
    </div>
  `,
})
export class AdminLoginPage {
  private readonly session = inject(StaffSession);
  private readonly router = inject(Router);

  protected readonly email = signal('');
  protected readonly password = signal('');
  protected readonly code = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<unknown>(null);

  protected submit(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.session.login(this.email().trim(), this.password(), this.code().trim()).subscribe({
      next: () => void this.router.navigate(['/admin']),
      error: (e: unknown) => {
        this.busy.set(false);
        this.code.set('');
        this.error.set(e);
      },
    });
  }
}
