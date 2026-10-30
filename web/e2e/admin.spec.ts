import { expect, openIn, test } from './support';

test('the staff area asks for a staff sign-in', async ({ page }) => {
  await openIn(page, 'fr', '/admin');
  await expect(page).toHaveURL(/\/admin\/login$/);
  await page.locator('#staff-email').fill('nobody@taxistes.tn');
  await page.locator('#staff-password').fill('not the password');
  await page.locator('#staff-code').fill('123456');
  const login = page.waitForResponse((r) => r.url().endsWith('/api/v1/admin/auth/login'));
  await page.getByRole('button', { name: 'Se connecter' }).click();
  expect((await login).status()).toBe(401);
  await expect(page.locator('.alert-error')).toContainText('incorrect');
});

test('a setup page without its link explains what is missing', async ({ page }) => {
  await openIn(page, 'en', '/admin/setup');
  await expect(page.locator('.alert-error')).toContainText('setup link');
});
