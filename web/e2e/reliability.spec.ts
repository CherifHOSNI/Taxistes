import { expect, openIn, test, uniquePlate } from './support';

test('a report card shows its reliability, which rises when others report the same problem', async ({ page, request }) => {
  const plate = uniquePlate();
  const send = async () => {
    const res = await request.post('/api/v1/reports', {
      // apps publish directly while attestation is off (dev); each call is another install
      headers: { 'X-Client-Platform': 'android', 'X-Install-Id': `e2e-${Math.random()}` },
      data: { incidentType: 'VERBAL_ABUSE', plate },
    });
    expect(res.status()).toBe(201);
    return (await res.json()).id as string;
  };
  const id = await send();

  await openIn(page, 'fr', `/reports/${id}`);
  await expect(page.locator('app-reliability-badge')).toHaveText('Fiabilité faible');

  await send();
  await page.reload();
  await expect(page.locator('app-reliability-badge')).toHaveText('Fiabilité moyenne');
});

test('declaring an identity document never shows its number again', async ({ page }) => {
  await openIn(page, 'fr', '/account');
  await page.getByRole('button', { name: 'Créer un compte anonyme' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.locator('input[type=checkbox]').check();
  await dialog.getByRole('button').last().click();
  await expect(page.getByRole('heading', { name: 'Fiabilité de vos signalements' })).toBeVisible();

  await page.getByLabel('Numéro', { exact: true }).fill('1234567');
  await page.getByRole('button', { name: 'Déclarer' }).click();
  await expect(page.getByText('une CIN a 8 chiffres')).toBeVisible();

  const cin = String(10_000_000 + Math.floor(Math.random() * 89_999_999));
  await page.getByLabel('Numéro', { exact: true }).fill(cin);
  await page.getByRole('button', { name: 'Déclarer' }).click();
  await expect(page.getByText(/Carte d’identité \(CIN\) déclarée le/)).toBeVisible();
  await expect(page.getByText(cin)).toHaveCount(0);

  await page.getByRole('button', { name: 'Retirer la pièce d’identité' }).click();
  await expect(page.getByRole('button', { name: 'Déclarer' })).toBeVisible();
});
