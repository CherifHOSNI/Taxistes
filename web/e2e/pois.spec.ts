import { expect, openIn, test } from './support';

test('the places layer loads airports and stations on demand, in the page language', async ({ page }) => {
  let requests = 0;
  page.on('request', (r) => {
    if (r.url().endsWith('/api/v1/pois')) requests++;
  });
  await openIn(page, 'fr', '/map?lat=36.85&lon=10.22&zoom=13');
  await expect(page.locator('.maplibregl-canvas')).toBeVisible();
  await page.waitForTimeout(500);
  expect(requests, 'not fetched before being asked for').toBe(0);

  await page.getByRole('button', { name: 'Types' }).click();
  const pois = page.waitForResponse((r) => r.url().endsWith('/api/v1/pois'));
  await page.getByLabel(/Afficher les lieux/).check();
  const bundle = await (await pois).json();
  expect(bundle.pois.some((p: { name: string }) => p.name === 'Aéroport international de Tunis–Carthage')).toBe(true);
  await expect(page.locator('.poi-legend')).toContainText('Gare routière / louages');

  // hiding and showing again does not fetch twice
  await page.getByLabel(/Afficher les lieux/).uncheck();
  await page.getByLabel(/Afficher les lieux/).check();
  expect(requests).toBe(1);
});
