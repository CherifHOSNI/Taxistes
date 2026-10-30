import { expect, openIn, test } from './support';

test('anonymous account: sign up, own report, withdraw, recover, sign out', async ({ page, context }) => {
  await openIn(page, 'en', '/account');
  await page.getByRole('button', { name: 'Create an anonymous account' }).click();

  // The recovery code is shown once and must be acknowledged.
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  const code = (await dialog.locator('.code-box').textContent())!.trim();
  expect(code).toMatch(/^[0-9A-Z]{5}(-[0-9A-Z]{5}){3}$/);
  await expect(dialog.getByRole('button', { name: 'Done' })).toBeDisabled();
  await dialog.getByLabel("I've saved this code").check();
  await dialog.getByRole('button', { name: 'Done' }).click();

  await expect(page.locator('.profile h1')).not.toHaveText('…');
  const pseudonym = (await page.locator('.profile h1').textContent())!.trim();
  await expect(page.getByText('This device')).toBeVisible();

  // A report sent while signed in carries the token and shows up in "My reports".
  await page.getByRole('link', { name: 'Report', exact: true }).click();
  await page.locator('.type-card', { hasText: 'Smoking' }).click();
  const sent = page.waitForRequest((r) => r.url().endsWith('/api/v1/reports') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Send report' }).click();
  expect((await sent).headers()['authorization']).toMatch(/^Bearer /);
  await page.getByRole('link', { name: 'My reports' }).click();

  const item = page.locator('app-my-reports li', { hasText: 'Smoking' });
  // web reports wait for a moderator (no device attestation on the web)
  await expect(item).toContainText('Pending');
  await item.getByRole('button', { name: 'Withdraw' }).click();
  await item.getByRole('button', { name: 'Withdraw' }).click();
  await expect(item).toContainText('Withdrawn');

  // The private key lives in IndexedDB: a reload keeps the session.
  await page.reload();
  await expect(page.locator('.profile h1')).toHaveText(pseudonym);

  // Recover the account in a fresh browser with the recovery code.
  const other = await context.browser()!.newContext();
  const page2 = await other.newPage();
  await openIn(page2, 'en', '/account');
  await page2.getByRole('button', { name: /bring it to this browser/ }).click();
  await page2.locator('#recovery-code').fill(code);
  await page2.getByRole('button', { name: 'Recover account' }).click();
  await page2.getByLabel("I've saved this code").check();
  await page2.getByRole('button', { name: 'Done' }).click();
  await expect(page2.locator('.profile h1')).toHaveText(pseudonym);
  await expect(page2.locator('app-my-reports li', { hasText: 'Smoking' })).toContainText('Withdrawn');

  // Recovery signed the first browser out: its next call drops back to the signed-out page.
  await page.reload();
  await expect(page.getByRole('button', { name: 'Create an anonymous account' })).toBeVisible();

  await page2.getByRole('button', { name: 'Sign out of this browser' }).click();
  await page2.getByRole('button', { name: 'Sign out', exact: true }).click();
  await expect(page2.getByRole('button', { name: 'Create an anonymous account' })).toBeVisible();
  await other.close();
});
