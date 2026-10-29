import { registerLocaleData } from '@angular/common';
import localeArTn from '@angular/common/locales/ar-TN';
import localeFr from '@angular/common/locales/fr';
import { bootstrapApplication } from '@angular/platform-browser';

import { App } from './app/app';
import { appConfig } from './app/app.config';
import { loadConfig } from './app/core/config';

// Dates and numbers are formatted per UI language (`DatePipe` with the language as locale).
registerLocaleData(localeFr, 'fr');
registerLocaleData(localeArTn, 'ar-TN');

loadConfig()
  .then((config) => bootstrapApplication(App, appConfig(config)))
  .catch((err) => console.error(err));
