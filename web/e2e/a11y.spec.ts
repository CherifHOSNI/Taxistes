import AxeBuilder from '@axe-core/playwright';
import { Page } from '@playwright/test';

import { Lang, expect, openIn, test } from './support';

/**
 * Automated accessibility audit (Phase 8): WCAG 2.2 A and AA rules from axe-core on every public page, in
 * French and in Tunisian (right to left). axe finds about a third of the problems; the rest needs a person
 * with a screen reader (docs/accessibility.md).
 */
async function audit(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    // the base map is a picture drawn by MapLibre: its labels are not part of the page
    .exclude('.maplibregl-canvas')
    .analyze();
  const summary = results.violations.map((v) => `${v.id} (${v.impact}): ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
  expect(summary, 'axe violations').toEqual([]);
}

const PAGES: { path: string; ready: (page: Page) => Promise<void> }[] = [
  { path: '/', ready: (page) => expect(page.locator('h1').first()).toBeVisible() },
  { path: '/map', ready: (page) => expect(page.locator('.maplibregl-canvas')).toBeVisible() },
  { path: '/report', ready: (page) => expect(page.locator('.type-card').first()).toBeVisible() },
  { path: '/taxi', ready: (page) => expect(page.locator('h1').first()).toBeVisible() },
  { path: '/account', ready: (page) => expect(page.locator('h1').first()).toBeVisible() },
  { path: '/about', ready: (page) => expect(page.locator('h1').first()).toBeVisible() },
  { path: '/emergency', ready: (page) => expect(page.locator('a[href^="tel:"]').first()).toBeVisible() },
  { path: '/rights', ready: (page) => expect(page.locator('section h2').first()).toBeVisible() },
  { path: '/stats', ready: (page) => expect(page.locator('table.grid tbody tr')).toHaveCount(7) },
  { path: '/taxi/qr?plate=123TU4567', ready: (page) => expect(page.locator('svg.code path')).toBeAttached() },
  { path: '/admin/login', ready: (page) => expect(page.locator('input[type=email]')).toBeVisible() },
];

for (const lang of ['fr', 'ar-TN'] as const satisfies Lang[]) {
  for (const { path, ready } of PAGES) {
    test(`${path} has no axe violation (${lang})`, async ({ page }) => {
      await openIn(page, lang, path);
      await ready(page);
      await audit(page);
    });
  }
}

test('the report form shows its errors accessibly, and the confirmation says what was masked', async ({ page }) => {
  await openIn(page, 'fr', '/report');
  await page.getByRole('button', { name: 'Envoyer le signalement' }).click();
  await expect(page.locator('.field-error').first()).toBeVisible();
  await audit(page);

  await page.locator('.type-card', { hasText: 'Refus de s' }).click();
  await page.locator('#description').fill('Il a refusé. Rappelez-moi au 98 123 456.');
  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Envoyer le signalement' }).click();
  expect((await created).status()).toBe(201);
  await expect(page.getByRole('status').filter({ hasText: 'nous avons retiré de votre description' })).toBeVisible();
  await audit(page);
});
