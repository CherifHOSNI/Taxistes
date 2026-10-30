import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  ApplicationConfig,
  ErrorHandler,
  inject,
  isDevMode,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { provideServiceWorker } from '@angular/service-worker';
import { TranslocoService, provideTransloco } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Session } from './account/session';
import { staffInterceptor } from './admin/admin-api';
import { routes } from './app.routes';
import { apiInterceptor } from './core/api-interceptor';
import { APP_CONFIG, AppConfig } from './core/config';
import { AppErrorHandler } from './core/error-handler';
import { LANGUAGES, LanguageService } from './core/language';
import { TranslocoHttpLoader } from './core/transloco-loader';

export function appConfig(config: AppConfig): ApplicationConfig {
  return {
    providers: [
      provideBrowserGlobalErrorListeners(),
      { provide: ErrorHandler, useClass: AppErrorHandler },
      { provide: APP_CONFIG, useValue: config },
      provideRouter(routes, withComponentInputBinding(), withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
      provideHttpClient(withInterceptors([apiInterceptor, staffInterceptor])),
      provideTransloco({
        config: {
          availableLangs: [...LANGUAGES],
          defaultLang: 'fr',
          fallbackLang: 'en',
          missingHandler: { useFallbackTranslation: true },
          reRenderOnLangChange: true,
          prodMode: !isDevMode(),
        },
        loader: TranslocoHttpLoader,
      }),
      provideAppInitializer(() => {
        const lang = inject(LanguageService).init();
        const transloco = inject(TranslocoService);
        const session = inject(Session);
        // Wait for the first translation so the page never flashes raw keys.
        return Promise.all([firstValueFrom(transloco.load(lang)), session.init()]);
      }),
      provideServiceWorker('ngsw-worker.js', {
        enabled: !isDevMode(),
        registrationStrategy: 'registerWhenStable:30000',
      }),
    ],
  };
}
