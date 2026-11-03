import { Page } from '@playwright/test';

import { expect, openIn, test } from './support';

/** A stand-in for the browser's speech API: `status` is what `available()` answers for on-device recognition. */
async function fakeSpeech(page: Page, status: string | null, brand = 'Google Chrome'): Promise<void> {
  await page.addInitScript(({ availability, brand }) => {
    Object.defineProperty(navigator, 'userAgentData', { get: () => ({ brands: [{ brand, version: '156' }] }) });
    class FakeRecognition {
      lang = '';
      interimResults = false;
      continuous = false;
      processLocally = false;
      onresult: ((e: unknown) => void) | null = null;
      onerror: ((e: unknown) => void) | null = null;
      onend: (() => void) | null = null;
      static options: unknown[] = [];
      static started: { lang: string; processLocally: boolean }[] = [];
      static available = availability === null ? undefined : (options: unknown) => {
        FakeRecognition.options.push(options);
        return Promise.resolve(availability);
      };
      start() {
        FakeRecognition.started.push({ lang: this.lang, processLocally: this.processLocally });
        setTimeout(() => {
          this.onresult?.({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'il a refusé la course' } }] });
          this.onend?.();
        }, 50);
      }
      stop() {}
      abort() {}
    }
    (window as unknown as { SpeechRecognition: unknown }).SpeechRecognition = FakeRecognition;
  }, { availability: status, brand });
}

test('dictation appears only with on-device recognition, and appends what was said', async ({ page }) => {
  await fakeSpeech(page, 'available');
  await openIn(page, 'fr', '/report');
  await page.locator('#description').fill('Gare de Tunis.');
  await page.getByRole('button', { name: 'Dicter' }).click();
  await expect(page.locator('#description')).toHaveValue('Gare de Tunis. il a refusé la course');

  const calls = await page.evaluate(() => {
    const R = (window as unknown as { SpeechRecognition: { options: unknown[]; started: unknown[] } }).SpeechRecognition;
    return { options: R.options, started: R.started };
  });
  expect(calls.options).toContainEqual({ langs: ['fr-FR'], processLocally: true });
  expect(calls.started).toEqual([{ lang: 'fr-FR', processLocally: true }]);
});

test('no dictation outside Google Chrome, whose look-alikes may crash on the question', async ({ page }) => {
  await fakeSpeech(page, 'available', 'Chromium');
  await openIn(page, 'fr', '/report');
  await expect(page.locator('#description')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Dicter' })).toHaveCount(0);
});

for (const status of ['downloadable', null]) {
  test(`no dictation when on-device recognition is ${status ?? 'unknown to the browser'}`, async ({ page }) => {
    await fakeSpeech(page, status);
    await openIn(page, 'fr', '/report');
    await expect(page.locator('#description')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Dicter' })).toHaveCount(0);
  });
}
