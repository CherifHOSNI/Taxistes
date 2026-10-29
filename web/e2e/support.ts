import { Page, expect, test as base } from '@playwright/test';

/** Every test fails on a console error or uncaught exception, e.g. a template that throws while rendering. */
export const test = base.extend<{ consoleGuard: void }>({
  consoleGuard: [
    async ({ page }, use) => {
      const errors: string[] = [];
      page.on('console', (m) => {
        // Expected API refusals (401 after a remote sign-out, 4xx validation) are logged by the browser.
        if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errors.push(m.text());
      });
      page.on('pageerror', (e) => errors.push(e.message));
      await use();
      expect(errors, 'console errors').toEqual([]);
    },
    { auto: true },
  ],
});

export { expect };

export type Lang = 'fr' | 'en' | 'ar-TN';

/** Opens the app in a given language, as if the user had picked it before. */
export async function openIn(page: Page, lang: Lang, path = '/'): Promise<void> {
  await page.addInitScript((l) => localStorage.setItem('taxistes.lang', l), lang);
  await page.goto(path);
  await expect(page.locator('html')).toHaveAttribute('lang', lang);
}

/** A plate nobody else uses, so each run starts from an empty taxi history. */
export function uniquePlate(): string {
  const n = (k: number) => Math.floor(Math.random() * 10 ** k).toString().padStart(k, '0');
  return `${n(3)} TU ${n(4)}`;
}

/** Waits for the MapLibre canvas, then clicks near its centre to drop a pin. */
export async function dropPin(page: Page, mapSelector: string): Promise<void> {
  const canvas = page.locator(`${mapSelector} canvas`);
  await expect(canvas).toBeVisible();
  await page.waitForTimeout(500); // style load
  const box = (await canvas.boundingBox())!;
  await canvas.click({ position: { x: box.width / 2, y: box.height / 2 } });
}
