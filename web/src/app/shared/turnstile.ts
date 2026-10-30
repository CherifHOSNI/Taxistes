import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  inject,
  model,
  viewChild,
} from '@angular/core';

import { APP_CONFIG } from '../core/config';
import { LanguageService } from '../core/language';

interface TurnstileApi {
  render(element: HTMLElement, options: Record<string, unknown>): string;
  reset(widgetId: string): void;
  remove(widgetId: string): void;
}

declare global {
  interface Window {
    turnstile?: TurnstileApi;
  }
}

const SCRIPT = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
let loading: Promise<TurnstileApi> | undefined;

/** Loads Cloudflare's script once, and only on pages that show the widget. */
function loadTurnstile(): Promise<TurnstileApi> {
  loading ??= new Promise<TurnstileApi>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = SCRIPT;
    script.async = true;
    script.onload = () => (window.turnstile ? resolve(window.turnstile) : reject(new Error('turnstile')));
    script.onerror = () => {
      loading = undefined;
      reject(new Error('turnstile'));
    };
    document.head.appendChild(script);
  });
  return loading;
}

/**
 * Cloudflare Turnstile, the anti-bot check web writes need (the web has no device attestation, plan
 * §9.10). Binds the token through `[(token)]`; a token is single use, so call `reset()` after each request.
 * Renders nothing when no site key is configured.
 */
@Component({
  selector: 'app-turnstile',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (enabled) {
    <div #box class="turnstile"></div>
  }`,
  styles: `
    .turnstile {
      min-height: 65px;
      margin-block: 8px;
    }
  `,
})
export class Turnstile {
  readonly token = model<string | null>(null);

  private readonly siteKey = inject(APP_CONFIG).turnstileSiteKey;
  private readonly lang = inject(LanguageService).current;
  private readonly box = viewChild<ElementRef<HTMLElement>>('box');
  private api?: TurnstileApi;
  private widgetId?: string;

  /** Whether writes from this page need a token at all. */
  readonly enabled = !!this.siteKey;

  constructor() {
    afterNextRender(() => void this.render());
    inject(DestroyRef).onDestroy(() => {
      if (this.api && this.widgetId) this.api.remove(this.widgetId);
    });
  }

  /** A fresh challenge for the next request. */
  reset(): void {
    this.token.set(null);
    if (this.api && this.widgetId) this.api.reset(this.widgetId);
  }

  private async render(): Promise<void> {
    const element = this.box()?.nativeElement;
    if (!element) return;
    try {
      this.api = await loadTurnstile();
    } catch {
      return; // blocked or offline: the server's 403 explains what is missing
    }
    this.widgetId = this.api.render(element, {
      sitekey: this.siteKey,
      language: this.lang() === 'ar-TN' ? 'ar' : this.lang(),
      callback: (token: string) => this.token.set(token),
      'expired-callback': () => this.token.set(null),
      'error-callback': () => this.token.set(null),
    });
  }
}
