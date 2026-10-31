import { expect, openIn, test } from './support';

test('the emergency page lists the four numbers as dialer links, reachable from the header', async ({ page }) => {
  await openIn(page, 'fr', '/');
  await page.getByRole('link', { name: 'Urgence' }).first().click();
  await expect(page).toHaveURL(/\/emergency$/);
  await expect(page.getByRole('heading', { level: 1, name: 'Urgence' })).toBeVisible();
  for (const [name, number] of [['Police', '197'], ['Garde nationale', '193'], ['SAMU', '190'], ['Protection civile', '198']]) {
    await expect(page.getByRole('link', { name: new RegExp(`${number}.*${name}`) })).toHaveAttribute('href', `tel:${number}`);
  }
});

test('the rights page shows the server text with its provisional warning, in the chosen language', async ({ page }) => {
  await openIn(page, 'fr', '/rights');
  await expect(page.getByRole('heading', { level: 1, name: 'Vos droits de passager' })).toBeVisible();
  await expect(page.getByRole('note')).toContainText('Texte provisoire');
  await expect(page.getByRole('heading', { level: 2 })).toHaveCount(5);

  await page.getByLabel('Langue').selectOption('ar-TN');
  await expect(page.getByRole('heading', { level: 1, name: 'حقوقك كراكب' })).toBeVisible();
});

test('a confirmed report links to the help pages', async ({ page }) => {
  await openIn(page, 'fr', '/report');
  await page.locator('.type-card', { hasText: 'Refus de s' }).click();
  const created = page.waitForResponse((r) => r.url().endsWith('/api/v1/reports') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Envoyer le signalement' }).click();
  expect((await created).status()).toBe(201);
  await page.locator('.help-links').getByRole('link', { name: 'Vos droits' }).click();
  await expect(page).toHaveURL(/\/rights$/);
});
