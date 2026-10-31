import { expect, openIn, test, uniquePlate } from './support';

test('the confirmation prints a summary of what was sent, and only that', async ({ page }) => {
  await page.addInitScript(() => {
    (window as unknown as { printed: number }).printed = 0;
    window.print = () => (window as unknown as { printed: number }).printed++;
  });
  await openIn(page, 'fr', '/report');
  await page.locator('.type-card', { hasText: 'Refus de s' }).click();
  const plate = uniquePlate();
  await page.locator('#plate').fill(plate);
  await page.locator('#description').fill('Il a refusé de me prendre. Rappelez-moi au 98 123 456.');
  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Envoyer le signalement' }).click();
  expect((await created).status()).toBe(201);

  // on screen the document stays hidden
  const summary = page.locator('app-report-summary');
  await expect(summary).toBeHidden();
  await page.getByRole('button', { name: 'Enregistrer le récapitulatif (PDF)' }).click();
  expect(await page.evaluate(() => (window as unknown as { printed: number }).printed)).toBe(1);

  await page.emulateMedia({ media: 'print' });
  await expect(summary).toBeVisible();
  await expect(summary).toContainText(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/);
  await expect(summary).toContainText("Refus de s'arrêter");
  await expect(summary.locator('app-plate bdi')).toHaveText(plate.split(' '));
  // the reporter's own words, before the server masked the phone number
  await expect(summary).toContainText('98 123 456');
  await expect(summary).toContainText("Ce n'est pas une plainte");
  await expect(page.locator('h1', { hasText: 'Merci pour votre signalement' })).toBeHidden();
});
