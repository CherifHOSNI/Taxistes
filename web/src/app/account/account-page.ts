import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Device, IdentityDocumentType } from '../api/api';
import { ErrorMessage } from '../core/error-message';
import { LanguageService } from '../core/language';
import { Icon } from '../shared/icon';
import { Turnstile } from '../shared/turnstile';
import { AccountApi } from './account-api';
import { MyReports } from './my-reports';
import { RecoveryCodeDialog } from './recovery-code-dialog';
import { Session } from './session';

type RecoverMode = 'code' | 'email';

@Component({
  selector: 'app-account-page',
  imports: [DatePipe, FormsModule, TranslocoPipe, ErrorMessage, Icon, MyReports, RecoveryCodeDialog, Turnstile],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage {
  protected readonly session = inject(Session);
  private readonly api = inject(AccountApi);
  protected readonly lang = inject(LanguageService).current;

  protected readonly busy = signal(false);
  protected readonly docType = signal<IdentityDocumentType>('CIN');
  protected readonly docNumber = signal('');
  protected readonly error = signal<unknown>(null);
  protected readonly notice = signal<string | null>(null);
  /** A recovery code to show once (after sign-up, recovery or regeneration). */
  protected readonly recoveryCode = signal<string | null>(null);

  // Signed out: sign-up (Turnstile when configured) and recovery form
  protected readonly captcha = signal<string | null>(null);
  protected readonly captchaMissing = signal(false);
  private readonly turnstile = viewChild(Turnstile);
  protected readonly recoverOpen = signal(false);
  protected readonly recoverMode = signal<RecoverMode>('code');
  protected readonly codeInput = signal('');
  protected readonly emailInput = signal('');
  protected readonly emailCodeInput = signal('');
  protected readonly emailCodeSent = signal(false);

  // Signed in
  protected readonly editingPseudonym = signal(false);
  protected readonly pseudonymInput = signal('');
  protected readonly devices = signal<Device[]>([]);
  protected readonly newEmail = signal('');
  protected readonly newEmailCode = signal('');
  protected readonly emailPending = signal(false);
  protected readonly dangerOpen = signal<'signOut' | 'erase' | null>(null);
  protected readonly withdrawOnErase = signal(false);

  constructor() {
    // Load the profile when signed in, in the current language (the pseudonym is localised),
    // and keep the account's preferred language in step with the interface.
    effect(() => {
      const lang = this.lang();
      if (!this.session.signedIn()) return;
      untracked(() => void this.syncProfile(lang));
    });
  }

  protected async createAccount(): Promise<void> {
    const turnstile = this.turnstile();
    if (turnstile?.enabled && !this.captcha()) {
      this.captchaMissing.set(true);
      return;
    }
    this.captchaMissing.set(false);
    await this.run(async () => {
      try {
        this.recoveryCode.set(await this.session.register(this.lang(), this.captcha()));
      } finally {
        turnstile?.reset(); // a token is single use
      }
    });
  }

  protected async sendRecoveryEmail(): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.api.emailRecoveryCode(this.emailInput().trim()));
      this.emailCodeSent.set(true);
    });
  }

  protected async recover(): Promise<void> {
    await this.run(async () => {
      const proof =
        this.recoverMode() === 'code'
          ? { recoveryCode: this.codeInput().trim() }
          : { email: this.emailInput().trim(), emailCode: this.emailCodeInput().trim() };
      const code = await this.session.recover(proof);
      this.recoverOpen.set(false);
      this.codeInput.set('');
      this.emailCodeInput.set('');
      if (code) this.recoveryCode.set(code);
    });
  }

  protected async regeneratePseudonym(): Promise<void> {
    await this.run(async () => {
      this.session.me.set(await firstValueFrom(this.api.updateMe({ regeneratePseudonym: true })));
    });
  }

  protected editPseudonym(): void {
    this.pseudonymInput.set(this.session.me()?.pseudonym ?? '');
    this.editingPseudonym.set(true);
  }

  /** Profile names hold no spaces: they become _ as the user types. */
  protected underscored(value: string): string {
    return value.replace(/\s/g, '_');
  }

  /** The server tidies the name up and refuses it when unfit, offensive or already taken. */
  protected async saveCustomPseudonym(): Promise<void> {
    await this.run(async () => {
      this.session.me.set(await firstValueFrom(this.api.updateMe({ pseudonym: this.pseudonymInput().trim() })));
      this.editingPseudonym.set(false);
    });
  }

  protected async newRecoveryCode(): Promise<void> {
    await this.run(async () => {
      const res = await firstValueFrom(this.api.newRecoveryCode());
      this.recoveryCode.set(res.recoveryCode ?? null);
      await this.session.loadMe();
    });
  }

  protected async startEmail(): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.api.startRecoveryEmail(this.newEmail().trim()));
      this.emailPending.set(true);
    });
  }

  protected async confirmEmail(): Promise<void> {
    await this.run(async () => {
      this.session.me.set(await firstValueFrom(this.api.confirmRecoveryEmail(this.newEmail().trim(), this.newEmailCode().trim())));
      this.emailPending.set(false);
      this.newEmail.set('');
      this.newEmailCode.set('');
      this.notice.set('account.recovery.emailSaved');
    });
  }

  protected async removeEmail(): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.api.removeRecoveryEmail());
      await this.session.loadMe();
    });
  }

  protected async declareIdentityDocument(): Promise<void> {
    await this.run(async () => {
      this.session.me.set(await firstValueFrom(this.api.declareIdentityDocument(this.docType(), this.docNumber().trim())));
      this.docNumber.set(''); // never kept in the page once sent
      this.notice.set('account.identity.saved');
    });
  }

  protected async removeIdentityDocument(): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.api.removeIdentityDocument());
      await this.session.loadMe();
    });
  }

  protected async revoke(device: Device): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.api.revokeDevice(device.id!));
      this.devices.update((list) => list.filter((d) => d.id !== device.id));
    });
  }

  protected async signOut(): Promise<void> {
    await this.run(async () => {
      await this.session.signOut();
      this.dangerOpen.set(null);
    });
  }

  protected async erase(): Promise<void> {
    await this.run(async () => {
      await this.session.erase(this.withdrawOnErase());
      this.dangerOpen.set(null);
      this.notice.set('account.erased');
    });
  }

  private async syncProfile(lang: string): Promise<void> {
    try {
      const me = await this.session.loadMe();
      if (me && me.locale !== lang) this.session.me.set(await firstValueFrom(this.api.updateMe({ locale: lang })));
      const list = await firstValueFrom(this.api.devices());
      this.devices.set(list.devices ?? []);
    } catch (e) {
      // Signed out remotely (recovered elsewhere, erased): the page simply shows the signed-out view.
      if (this.session.signedIn()) this.error.set(e);
    }
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    try {
      await action();
    } catch (e) {
      this.error.set(e);
    } finally {
      this.busy.set(false);
    }
  }
}
