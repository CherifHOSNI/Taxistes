import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests against a running backend (`cd backend && ./mvnw spring-boot:run`). Every run sends a
 * few reports from the same address, so raise the cap: `TAXISTES_REPORTS_MAX_PER_HOUR_PER_IP=1000`.
 * `npm run e2e` starts `ng serve` unless E2E_BASE_URL points at an app that is already up.
 */
const baseURL = process.env['E2E_BASE_URL'] ?? 'http://localhost:4200';

export default defineConfig({
  testDir: 'e2e',
  fullyParallel: false,
  retries: process.env['CI'] ? 1 : 0,
  reporter: process.env['CI'] ? 'github' : 'list',
  use: { baseURL, trace: 'retain-on-failure' },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'] }, testMatch: /rtl\.spec\.ts/ },
  ],
  webServer: process.env['E2E_BASE_URL']
    ? undefined
    : { command: 'npm start', url: baseURL, reuseExistingServer: true, timeout: 120_000 },
});
