import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';
import { Observable } from 'rxjs';

import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { AdminApi, setupUrl } from './admin-api';
import { StaffDto, StaffRole, StaffSession, StaffSetupLink } from './staff-session';

@Component({
  selector: 'app-admin-staff-page',
  imports: [DatePipe, FormsModule, TranslocoPipe, ErrorMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <h1>{{ 'admin.staff.title' | transloco }}</h1>
      <app-error [error]="error()" />

      @if (link(); as l) {
        <section class="card">
          <p class="alert alert-success" role="status">{{ 'admin.staff.linkFor' | transloco: { email: l.staff?.email } }}</p>
          <p class="code-box" dir="ltr">{{ url(l) }}</p>
          <p class="small muted">{{ 'admin.staff.linkHint' | transloco: { date: (l.expiresAt | date: 'medium' : undefined : lang()) } }}</p>
          <button type="button" class="btn btn-small" (click)="link.set(null)">{{ 'common.done' | transloco }}</button>
        </section>
      }

      <form class="card" novalidate (submit)="$event.preventDefault(); create()">
        <h2>{{ 'admin.staff.add' | transloco }}</h2>
        <div class="row">
          <input type="email" name="email" class="ltr-input grow" dir="ltr" [attr.aria-label]="'admin.login.email' | transloco"
            [placeholder]="'admin.login.email' | transloco" [ngModel]="email()" (ngModelChange)="email.set($event)" />
          <select name="role" class="narrow" [ngModel]="role()" (ngModelChange)="role.set($event)"
            [attr.aria-label]="'admin.staff.role' | transloco">
            <option value="MODERATOR">{{ 'admin.role.MODERATOR' | transloco }}</option>
            <option value="ADMIN">{{ 'admin.role.ADMIN' | transloco }}</option>
          </select>
          <button type="submit" class="btn btn-primary" [disabled]="busy() || !email().trim()">{{ 'admin.staff.create' | transloco }}</button>
        </div>
      </form>

      <section class="card">
        @for (s of staff(); track s.id) {
          <div class="row member">
            <span dir="ltr" class="grow">{{ s.email }}</span>
            <span class="chip">{{ 'admin.role.' + s.role | transloco }}</span>
            @if (s.disabled) {
              <span class="chip chip-REMOVED">{{ 'admin.staff.disabled' | transloco }}</span>
            } @else if (!s.setUp) {
              <span class="chip chip-PENDING">{{ 'admin.staff.notSetUp' | transloco }}</span>
            }
            <span class="small muted">
              {{ s.lastLoginAt ? (s.lastLoginAt | date: 'short' : undefined : lang()) : ('admin.staff.never' | transloco) }}
            </span>
            @if (s.id !== me()?.id) {
              @if (!s.disabled) {
                <button type="button" class="btn btn-small" [disabled]="busy()" (click)="reset(s)">{{ 'admin.staff.reset' | transloco }}</button>
              }
              <button type="button" class="btn btn-small" [class.btn-danger]="!s.disabled" [disabled]="busy()"
                (click)="toggle(s)">{{ (s.disabled ? 'admin.staff.enable' : 'admin.staff.disable') | transloco }}</button>
            }
          </div>
        }
      </section>
    </div>
  `,
  styles: `
    .grow {
      flex: 1;
      min-width: 200px;
    }
    .narrow {
      width: auto;
    }
    .member {
      padding: 8px 0;
      border-block-end: 1px solid var(--border);
    }
    .code-box {
      overflow-wrap: anywhere;
    }
  `,
})
export class AdminStaffPage implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly lang = inject(LanguageService).current;
  protected readonly me = inject(StaffSession).staff;

  protected readonly staff = signal<StaffDto[]>([]);
  protected readonly email = signal('');
  protected readonly role = signal<StaffRole>('MODERATOR');
  protected readonly link = signal<StaffSetupLink | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<unknown>(null);

  ngOnInit(): void {
    this.reload();
  }

  protected url(link: StaffSetupLink): string {
    return setupUrl(link.setupToken!);
  }

  protected create(): void {
    this.run(this.api.createStaff(this.email().trim(), this.role()), (l) => {
      this.email.set('');
      this.link.set(l);
    });
  }

  protected reset(s: StaffDto): void {
    this.run(this.api.resetStaff(s.id!), (l) => this.link.set(l));
  }

  protected toggle(s: StaffDto): void {
    this.run(this.api.setStaffDisabled(s.id!, !s.disabled), () => undefined);
  }

  private run<T>(call: Observable<T>, done: (value: T) => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (value) => {
        this.busy.set(false);
        done(value);
        this.reload();
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(e);
      },
    });
  }

  private reload(): void {
    this.api.staff().subscribe({ next: (s) => this.staff.set(s), error: (e: unknown) => this.error.set(e) });
  }
}
