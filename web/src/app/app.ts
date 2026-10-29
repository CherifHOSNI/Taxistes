import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { Session } from './account/session';
import { LANGUAGES, Language, LanguageService } from './core/language';
import { Icon } from './shared/icon';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
})
export class App {
  protected readonly language = inject(LanguageService);
  protected readonly session = inject(Session);
  protected readonly languages = LANGUAGES;
  protected readonly languageNames: Record<Language, string> = { fr: 'Français', en: 'English', 'ar-TN': 'تونسي' };

  protected setLanguage(value: string): void {
    this.language.use(value as Language);
  }
}
