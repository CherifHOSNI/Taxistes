import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ErrorMessage } from '../core/error-message';
import { StaffSession, TotpEnrolment } from './staff-session';

const PASSWORD_MIN = 12;

/** Opens a setup link (`/admin/setup#<token>`): add the authenticator, choose a password, sign in. */
@Component({
  selector: 'app-admin-setup-page',
  imports: [FormsModule, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page page-narrow">
      <h1>{{ 'admin.setup.title' | transloco }}</h1>
      @if (!token) {
        <p class="alert alert-error" role="alert">{{ 'admin.setup.noToken' | transloco }}</p>
      } @else if (enrolment(); as e) {
        <form class="card" novalidate (submit)="$event.preventDefault(); submit()">
          <p>{{ 'admin.setup.for' | transloco: { email: e.email } }}</p>
          <h2>1. {{ 'admin.setup.authenticator' | transloco }}</h2>
          <p class="small">{{ 'admin.setup.authenticatorHint' | transloco }}</p>
          <p class="code-box" dir="ltr">{{ grouped() }}</p>
          <p class="small"><a [href]="e.otpauthUri">{{ 'admin.setup.openApp' | transloco }}</a></p>

          <h2>2. {{ 'admin.setup.password' | transloco }}</h2>
          <div class="field">
            <label for="setup-password">{{ 'admin.setup.newPassword' | transloco }}</label>
            <input id="setup-password" type="password" name="password" autocomplete="new-password" dir="ltr"
              [ngModel]="password()" (ngModelChange)="password.set($event)" />
            <span class="hint">{{ 'admin.setup.passwordHint' | transloco: { min: passwordMin } }}</span>
          </div>
          <div class="field">
            <label for="setup-confirm">{{ 'admin.setup.confirm' | transloco }}</label>
            <input id="setup-confirm" type="password" name="confirm" autocomplete="new-password" dir="ltr"
              [ngModel]="confirm()" (ngModelChange)="confirm.set($event)" />
          </div>

          <h2>3. {{ 'admin.setup.firstCode' | transloco }}</h2>
          <div class="field">
            <label for="setup-code">{{ 'admin.login.code' | transloco }}</label>
            <input id="setup-code" type="text" name="code" inputmode="numeric" autocomplete="one-time-code"
              maxlength="6" class="ltr-input" dir="ltr" [ngModel]="code()" (ngModelChange)="code.set($event)" />
          </div>
          @if (tried() && problem(); as p) {
            <p class="field-error" role="alert">{{ p | transloco: { min: passwordMin } }}</p>
          }
          <app-error [error]="error()" />
          <button type="submit" class="btn btn-primary" [disabled]="busy()">{{ 'admin.setup.submit' | transloco }}</button>
        </form>
      } @else {
        <app-error [error]="error()" />
        @if (!error()) {
          <p class="muted">{{ 'common.loading' | transloco }}</p>
        }
      }
    </div>
  `,
})
export class AdminSetupPage implements OnInit {
  private readonly session = inject(StaffSession);
  private readonly router = inject(Router);

  /** From the URL fragment, which browsers never send to a server. */
  protected readonly token = decodeURIComponent(location.hash.replace(/^#/, ''));
  protected readonly passwordMin = PASSWORD_MIN;
  protected readonly enrolment = signal<TotpEnrolment | null>(null);
  protected readonly password = signal('');
  protected readonly confirm = signal('');
  protected readonly code = signal('');
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<unknown>(null);

  protected readonly grouped = computed(() => (this.enrolment()?.secret ?? '').replace(/(.{4})/g, '$1 ').trim());
  protected readonly problem = computed(() => {
    if (this.password().length < PASSWORD_MIN) return 'admin.setup.passwordHint';
    if (this.password() !== this.confirm()) return 'admin.setup.mismatch';
    if (!/^\d{6}$/.test(this.code().trim())) return 'admin.setup.codeMissing';
    return null;
  });

  ngOnInit(): void {
    if (!this.token) return;
    this.session.startSetup(this.token).subscribe({
      next: (e) => this.enrolment.set(e),
      error: (e: unknown) => this.error.set(e),
    });
  }

  protected submit(): void {
    this.tried.set(true);
    if (this.problem() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.session.completeSetup(this.token, this.password(), this.code().trim()).subscribe({
      next: () => {
        history.replaceState(null, '', location.pathname); // the link is spent; keep it out of the history
        void this.router.navigate(['/admin']);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.code.set('');
        this.error.set(e);
      },
    });
  }
}
