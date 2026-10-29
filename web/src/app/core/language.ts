import { DOCUMENT } from '@angular/common';
import { Injectable, inject, signal } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';

/** The three UI languages; `ar-TN` is Tunisian dialect in Arabic script (RTL). */
export const LANGUAGES = ['fr', 'en', 'ar-TN'] as const;
export type Language = (typeof LANGUAGES)[number];

const KEY = 'taxistes.lang';

export function isLanguage(value: unknown): value is Language {
  return LANGUAGES.includes(value as Language);
}

/** Best match for the browser's preferences: French unless the user prefers English or Arabic. */
export function preferredLanguage(stored: string | null, browser: readonly string[]): Language {
  if (isLanguage(stored)) return stored;
  for (const tag of browser) {
    const lang = tag.toLowerCase().split('-')[0];
    if (lang === 'ar') return 'ar-TN';
    if (lang === 'fr' || lang === 'en') return lang;
  }
  return 'fr';
}

@Injectable({ providedIn: 'root' })
export class LanguageService {
  private readonly transloco = inject(TranslocoService);
  private readonly document = inject(DOCUMENT);

  readonly current = signal<Language>('fr');

  init(): Language {
    let stored: string | null = null;
    try {
      stored = localStorage.getItem(KEY);
    } catch {
      // storage blocked
    }
    const lang = preferredLanguage(stored, navigator.languages ?? [navigator.language]);
    this.apply(lang);
    return lang;
  }

  use(lang: Language): void {
    try {
      localStorage.setItem(KEY, lang);
    } catch {
      // storage blocked: the choice lasts for this page only
    }
    this.apply(lang);
  }

  private apply(lang: Language): void {
    const html = this.document.documentElement;
    html.lang = lang;
    html.dir = lang === 'ar-TN' ? 'rtl' : 'ltr';
    this.transloco.setActiveLang(lang);
    this.current.set(lang);
  }
}
