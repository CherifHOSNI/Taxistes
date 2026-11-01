import { expect, openIn, test } from './support';

test('the statistics page shows a weekday × time grid for Tunisia, then for a picked zone', async ({ page }) => {
  await openIn(page, 'fr', '/stats');
  await expect(page.getByRole('heading', { level: 1, name: 'Quand ont lieu les problèmes' })).toBeVisible();
  const grid = page.locator('table.grid');
  await expect(grid.locator('tbody tr')).toHaveCount(7);
  await expect(grid.locator('tbody tr').first().locator('th')).toHaveText('lundi');
  await expect(grid.locator('thead th')).toHaveCount(10); // day, 8 slots, total

  const stats = page.waitForResponse((r) => r.url().includes('/api/v1/stats/times?area=TN-12'));
  await page.locator('#area-search').fill('Ariana');
  await page.getByRole('option').filter({ hasText: 'Gouvernorat' }).first().click();
  expect((await stats).status()).toBe(200);
  await expect(page).toHaveURL(/area=TN-12/);
  await expect(page.locator('.picked strong')).toHaveText('Ariana');
  await page.getByRole('button', { name: 'Toute la Tunisie' }).click();
  await expect(page).not.toHaveURL(/area=/);
});

test('a report card links to the statistics of its zone', async ({ page, request }) => {
  const created = await request.post('/api/v1/reports', {
    headers: { 'X-Client-Platform': 'android' },
    data: { incidentType: 'SMOKING', location: { mode: 'AREA', areaCode: 'TN-12-51' } },
  });
  const { id } = await created.json();
  await openIn(page, 'fr', `/reports/${id}`);
  await page.getByRole('link', { name: /Quand ont lieu les problèmes à/ }).click();
  await expect(page).toHaveURL(/\/stats\?area=TN-12-51/);
  await expect(page.locator('table.grid tbody tr')).toHaveCount(7);
});
