import { Lang, dropPin, expect, openIn, test, uniquePlate } from './support';

const TEXT: Record<Lang, { type: string; send: string; thanks: string; pending: string }> = {
  fr: { type: 'Refus de s', send: 'Envoyer le signalement', thanks: 'Merci pour votre signalement', pending: 'après vérification' },
  en: { type: 'Refused to stop', send: 'Send report', thanks: 'Thank you for your report', pending: 'once a moderator' },
  'ar-TN': { type: 'ما حبش يوقف', send: 'إبعث البلاغ', thanks: 'يعيشك على البلاغ', pending: 'مودراتور' },
};

for (const lang of ['fr', 'en', 'ar-TN'] as const) {
  test(`anonymous report with a pin waits for moderation (${lang})`, async ({ page }) => {
    const t = TEXT[lang];
    const plate = uniquePlate();
    await openIn(page, lang, '/report');

    // Submitting empty shows the type error and sends nothing.
    await page.getByRole('button', { name: t.send }).click();
    await expect(page.locator('.field-error').first()).toBeVisible();

    await page.locator('.type-card', { hasText: t.type }).click();
    await page.locator('#plate').fill(plate);
    await dropPin(page, 'app-location-picker');
    await expect(page.locator('app-location-picker .ltr-input')).toBeVisible();

    const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
    await page.getByRole('button', { name: t.send }).click();
    const response = await created;
    expect(response.status()).toBe(201);
    const body = response.request().postDataJSON();
    // approximate is the default, and the pin is snapped to the 100 m grid in the browser
    expect(body.location.mode).toBe('APPROXIMATE');
    expect(body.location.areaCode).toBeUndefined();
    for (const n of [body.location.point.lat, body.location.point.lon]) expect(Math.round(n * 1000) / 1000).toBe(n);
    expect(response.request().headers()['x-client-platform']).toBe('WEB');
    await expect(page.getByRole('heading', { name: t.thanks })).toBeVisible();
    // web reports have no device attestation, so they always wait for a moderator (plan §9.10); the page
    // shows the status of the response (its body is not read here: Chrome sometimes drops it)
    await expect(page.getByText(t.pending)).toBeVisible();

    // Not counted publicly until published.
    await page.goto(`/taxi?plate=${encodeURIComponent(plate.replace(/ /g, ''))}`);
    await expect(page.locator('.card.empty')).toBeVisible();
  });
}

test('the "Other" type requires a description', async ({ page }) => {
  await openIn(page, 'en', '/report');
  await page.locator('.type-card', { has: page.getByText('Other', { exact: true }) }).click();
  await page.getByRole('button', { name: 'Send report' }).click();
  await expect(page.getByText('Describe the incident when you choose')).toBeVisible();
});

test('an AREA report sends the picked area and no coordinates', async ({ page }) => {
  await openIn(page, 'fr', '/report');
  await page.locator('.type-card', { hasText: TEXT.fr.type }).click();
  // a pin dropped first must not leak once the reporter switches to an area
  await dropPin(page, 'app-location-picker');
  await page.getByRole('radio', { name: 'Seulement une zone' }).check();
  await page.locator('#area-search').fill('menzah 6');
  await page.locator('#area-results button', { hasText: 'El Menzah 6' }).first().click();
  await expect(page.locator('app-area-picker .picked')).toContainText('Quartier');

  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: TEXT.fr.send }).click();
  const response = await created;
  expect(response.status()).toBe(201);
  const sent = response.request().postData() ?? '';
  expect(JSON.parse(sent).location).toEqual({ mode: 'AREA', areaCode: 'OSM-N1164941677' });
  expect(sent).not.toMatch(/lat|lon/);
  await expect(page.getByText('Placé dans : El Menzah 6')).toBeVisible();
});

test('a louage offers its own problems and sends its kind', async ({ page }) => {
  await openIn(page, 'fr', '/report');
  // a taxi: the meter is offered, louage problems are not
  await expect(page.locator('.type-card', { hasText: 'Compteur éteint' })).toBeVisible();
  await expect(page.locator('.type-card', { hasText: 'Passagers en surnombre' })).toHaveCount(0);

  await page.locator('.type-card', { hasText: 'Compteur éteint' }).click();
  await page.getByRole('radio', { name: 'Louage' }).check();
  // the meter doesn't apply to a louage: the choice is dropped
  await expect(page.locator('.type-card', { hasText: 'Compteur éteint' })).toHaveCount(0);
  await expect(page.locator('.type-card.selected')).toHaveCount(0);

  await page.locator('.type-card', { hasText: 'Passagers en surnombre' }).click();
  await page.locator('#plate').fill(uniquePlate());
  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: TEXT.fr.send }).click();
  const response = await created;
  expect(response.status()).toBe(201);
  expect(response.request().postDataJSON()).toMatchObject({ incidentType: 'OVERLOADED', vehicleKind: 'LOUAGE' });
});

test('a taxi page opens the form on its kind of vehicle', async ({ page }) => {
  await openIn(page, 'fr', '/report?vehicle=COLLECTIVE');
  await expect(page.getByRole('radio', { name: 'Taxi collectif' })).toBeChecked();
  await expect(page.locator('.type-card', { hasText: 'Refus de destination' })).toHaveCount(0);
});
