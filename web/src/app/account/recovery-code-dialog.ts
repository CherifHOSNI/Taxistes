import { ChangeDetectionStrategy, Component, ElementRef, effect, input, output, signal, viewChild } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { Icon } from '../shared/icon';

/** Shows a recovery code once. The server keeps only its hash, so it can never be shown again. */
@Component({
  selector: 'app-recovery-code-dialog',
  imports: [TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog #dialog aria-labelledby="recovery-title" (cancel)="$event.preventDefault()">
      <h2 id="recovery-title"><app-icon name="key" /> {{ 'account.recovery.codeTitle' | transloco }}</h2>
      <p>{{ 'account.recovery.codeBody' | transloco }}</p>
      <code class="code-box">{{ code() }}</code>
      <div class="row actions">
        <button type="button" class="btn btn-small" (click)="copy()">
          <app-icon name="copy" [size]="18" />
          {{ (copied() ? 'common.copied' : 'common.copy') | transloco }}
        </button>
      </div>
      <label class="row confirm">
        <input type="checkbox" [checked]="saved()" (change)="saved.set(!saved())" />
        {{ 'account.recovery.saved' | transloco }}
      </label>
      <button type="button" class="btn btn-primary" [disabled]="!saved()" (click)="close()">
        {{ 'common.done' | transloco }}
      </button>
    </dialog>
  `,
  styles: `
    .actions {
      margin-block: 12px;
    }
    .confirm {
      margin-block: 16px;
      flex-wrap: nowrap;
      align-items: flex-start;
    }
  `,
})
export class RecoveryCodeDialog {
  readonly code = input<string | null>(null);
  readonly closed = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  protected readonly saved = signal(false);
  protected readonly copied = signal(false);

  constructor() {
    effect(() => {
      const dialog = this.dialog().nativeElement;
      if (this.code()) {
        this.saved.set(false);
        this.copied.set(false);
        if (!dialog.open) dialog.showModal();
      } else if (dialog.open) {
        dialog.close();
      }
    });
  }

  protected async copy(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.code() ?? '');
      this.copied.set(true);
    } catch {
      // clipboard refused: the code is selectable as text
    }
  }

  protected close(): void {
    this.dialog().nativeElement.close();
    this.closed.emit();
  }
}
