import { expect, openIn, test, uniquePlate } from './support';

test('the home page lands on the best and worst taxis', async ({ page }) => {
  await openIn(page, 'fr', '/');
  await expect(page.getByRole('heading', { name: 'Les mieux notés' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Les plus signalés' })).toBeVisible();
  const first = page.locator('.ranking.best .taxi-row').first();
  const empty = page.getByText('Pas encore assez de signalements pour établir un classement.');
  // the ranking has loaded (its first computation after a restart reads every report)
  await expect(first.or(empty.first())).toBeVisible({ timeout: 15_000 });
  if (await first.count()) {
    await first.click();
    await expect(page).toHaveURL(/\/taxi\?/);
    await expect(page.locator('.card.taxi')).toBeVisible();
  } else {
    // nobody praised yet; the worst list may already hold taxis reported by other tests
    await expect(page.locator('.ranking.best').getByText('Pas encore assez de signalements')).toBeVisible();
  }
});

test('tapping a point on the map opens that report', async ({ page, request }) => {
  // somewhere in the Tataouine desert, far from the cities, on the public 100 m grid (one spot per run)
  const lat = 31.4 + Math.floor(Math.random() * 300) / 1000;
  const lon = 9.7 + Math.floor(Math.random() * 300) / 1000;
  const created = await request.post('/api/v1/reports', {
    headers: { 'X-Client-Platform': 'android' }, // apps publish directly while attestation is off (dev)
    data: { incidentType: 'SMOKING', location: { mode: 'EXACT', point: { lat, lon } } },
  });
  expect(created.status()).toBe(201);
  const { id } = await created.json();

  const points = page.waitForResponse((r) => r.url().includes('/api/v1/reports?') && r.ok());
  await openIn(page, 'fr', `/map?lat=${lat}&lon=${lon}&zoom=17`);
  const canvas = page.locator('.map canvas');
  await expect(canvas).toBeVisible();
  await points;
  await page.waitForTimeout(800); // the GeoJSON source renders on the next frame
  const box = (await canvas.boundingBox())!;
  await canvas.click({ position: { x: box.width / 2, y: box.height / 2 } });
  await expect(page).toHaveURL(new RegExp(`/reports/${id}$`));

  // coming back to the map, by its link or by the back button, keeps the place and the zoom level
  const view = `lat=${lat.toFixed(5)}&lon=${lon.toFixed(5)}&zoom=17.00`;
  const pointsAgain = page.waitForResponse((r) => r.url().includes('/api/v1/reports?') && r.ok());
  await page.getByRole('link', { name: /Retour à la carte/ }).click();
  await expect(page).toHaveURL(new RegExp(`/map\\?${view}$`));
  await pointsAgain;
  await page.waitForTimeout(800);
  await canvas.click({ position: { x: box.width / 2, y: box.height / 2 } });
  await expect(page).toHaveURL(new RegExp(`/reports/${id}$`));
  await page.goBack();
  await expect(page).toHaveURL(new RegExp(`/map\\?${view}$`));
});

test('praising a taxi needs its plate or number', async ({ page }) => {
  await openIn(page, 'fr', '/report?kind=positive');
  await expect(page.getByRole('heading', { name: 'Saluer un bon taxi' })).toBeVisible();
  // only the positive types are offered
  await expect(page.locator('.type-card', { hasText: 'Refus de s' })).toHaveCount(0);
  await page.locator('.type-card', { hasText: 'Tarif conforme' }).click();
  await page.getByRole('button', { name: 'Envoyer mon avis' }).click();
  await expect(page.getByText('Indiquez la plaque ou le numéro du taxi.')).toBeVisible();

  await page.locator('#plate').fill(uniquePlate());
  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Envoyer mon avis' }).click();
  expect((await created).status()).toBe(201);
  await expect(page.getByRole('heading', { name: 'Merci pour ce retour' })).toBeVisible();
});
