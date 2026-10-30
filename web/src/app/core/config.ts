import { InjectionToken } from '@angular/core';

/**
 * Deployment settings read from `/config.json` at startup, so one build runs on any host
 * (the container rewrites the file from environment variables).
 */
export interface AppConfig {
  /** MapLibre style URL. Production must point at the self-hosted Tunisia tiles. */
  mapStyleUrl: string;
  /**
   * Cloudflare Turnstile site key. Web writes (reports, accounts, flags) need its token once the API
   * requires attestation; empty = no widget. `1x00000000000000000000AA` always passes (development).
   */
  turnstileSiteKey: string;
}

export const DEFAULT_CONFIG: AppConfig = {
  mapStyleUrl: 'https://tiles.openfreemap.org/styles/liberty',
  turnstileSiteKey: '',
};

export const APP_CONFIG = new InjectionToken<AppConfig>('APP_CONFIG');

export async function loadConfig(): Promise<AppConfig> {
  try {
    const response = await fetch('config.json', { cache: 'no-cache' });
    if (response.ok) return { ...DEFAULT_CONFIG, ...(await response.json()) };
  } catch {
    // offline first load or missing file: development defaults
  }
  return DEFAULT_CONFIG;
}
