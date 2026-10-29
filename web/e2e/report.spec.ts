import { Lang, dropPin, expect, openIn, test, uniquePlate } from './support';

const TEXT: Record<Lang, { type: string; send: string; thanks: string; taxi: string }> = {
  fr: { type: 'Refus de s', send: 'Envoyer le signalement', thanks: 'Merci pour votre signalement', taxi: 'signalement(s)' },
  en: { type: 'Refused to stop', send: 'Send report', thanks: 'Thank you for your report', taxi: 'report(s)' },
  'ar-TN': { type: 'ما حبش يوقف', send: 'إبعث البلاغ', thanks: 'يعيشك على البلاغ', taxi: 'بلاغ' },
};

for (const lang of ['fr', 'en', 'ar-TN'] as const) {
  test(`anonymous report with a pin, then taxi lookup (${lang})`, async ({ page }) => {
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
    expect(body.shareExactLocation).toBe(false); // approximate is the default
    expect(response.request().headers()['x-client-platform']).toBe('WEB');
    await expect(page.getByRole('heading', { name: t.thanks })).toBeVisible();

    // The taxi page finds the plate however it was typed.
    await page.goto(`/taxi?plate=${encodeURIComponent(plate.replace(/ /g, ''))}`);
    await expect(page.locator('.taxi .total strong')).toHaveText('1');
    await expect(page.locator('.taxi')).toContainText(t.type);
  });
}

test('the "Other" type requires a description', async ({ page }) => {
  await openIn(page, 'en', '/report');
  await page.locator('.type-card', { has: page.getByText('Other', { exact: true }) }).click();
  await page.getByRole('button', { name: 'Send report' }).click();
  await expect(page.getByText('Describe the incident when you choose')).toBeVisible();
});
