import { expect, openIn, test } from './support';

test('Tunisian dialect renders right-to-left and switches back', async ({ page }) => {
  await openIn(page, 'ar-TN');
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('التاكسيات، كيف يشوفوهم الركّاب');
  await expect(page.locator('.lang-picker select')).toHaveValue('ar-TN');

  // Incident labels come from the API in the same language.
  await page.goto('/report');
  await expect(page.locator('.type-card').first()).toContainText('ما حبش يوقف');

  await page.locator('.lang-picker select').selectOption('fr');
  await expect(page.locator('html')).toHaveAttribute('dir', 'ltr');
  await expect(page.locator('.type-card').first()).toContainText("Refus de s'arrêter");
});

test('a plate reads as on the car: series on the right in Arabic, on the left in French', async ({ page, request }) => {
  const plate = `${100 + Math.floor(Math.random() * 900)}TU${1000 + Math.floor(Math.random() * 9000)}`;
  const created = await request.post('/api/v1/reports', {
    headers: { 'X-Client-Platform': 'android' }, // apps publish directly while attestation is off (dev)
    data: { incidentType: 'SMOKING', plate },
  });
  expect(created.status()).toBe(201);
  const [series, number] = plate.split('TU');

  for (const [lang, word, seriesOnTheRight] of [['ar-TN', 'تونس', true], ['fr', 'TU', false]] as const) {
    await openIn(page, lang, `/taxi?plate=${plate}`);
    const parts = page.locator('app-plate').first().locator('bdi');
    await expect(parts).toHaveText([series, word, number]);
    const first = (await parts.first().boundingBox())!;
    const last = (await parts.last().boundingBox())!;
    expect(first.x > last.x, `series on the ${seriesOnTheRight ? 'right' : 'left'} (${lang})`).toBe(seriesOnTheRight);
  }
});
