import { expect, openIn, test } from './support';

const PRAISE = ['COURTEOUS', 'FAIR_FARE', 'CLEAN_TAXI', 'GOOD_DRIVING', 'HELPFUL'];

function randomPlate(): string {
  return `${700 + Math.floor(Math.random() * 99)}TU${1000 + Math.floor(Math.random() * 8999)}`;
}

test('a well-liked taxi shows its badge, and its QR code leads back to it to praise it', async ({ page, request }) => {
  const plate = randomPlate();
  const devices = Array.from({ length: 5 }, () => `e2e-badge-${crypto.randomUUID()}`);
  for (let i = 0; i < 8; i++) {
    const res = await request.post('/api/v1/reports', {
      headers: { 'X-Client-Platform': 'android', 'X-Install-Id': devices[i % devices.length] },
      data: { incidentType: PRAISE[i % PRAISE.length], plate },
    });
    expect(res.status()).toBe(201);
  }

  await openIn(page, 'fr', `/taxi?plate=${plate}`);
  await expect(page.locator('app-liked-badge')).toContainText('Apprécié par les passagers');

  await page.getByRole('link', { name: 'QR code à afficher dans ce taxi' }).click();
  await expect(page).toHaveURL(new RegExp(`/taxi/qr\\?plate=${plate}`));
  await expect(page.getByRole('img', { name: /QR code menant à la fiche du taxi/ })).toBeVisible();
  const target = (await page.locator('.url').textContent())!.trim();
  expect(target).toMatch(new RegExp(`/taxi\\?plate=${plate}&qr=1$`));

  // what a passenger's camera opens
  await page.goto(new URL(target).pathname + new URL(target).search);
  await expect(page.getByRole('heading', { name: 'Vous êtes dans ce taxi ?' })).toBeVisible();
  await page.locator('.in-taxi').getByRole('link', { name: 'Féliciter ce taxi' }).click();
  await expect(page).toHaveURL(/\/report\?kind=positive&plate=/);
  await expect(page.locator('#plate')).toHaveValue(plate);
});

test('the QR landing still offers to report a taxi nobody reported yet', async ({ page }) => {
  const plate = randomPlate();
  await openIn(page, 'fr', `/taxi?plate=${plate}&qr=1`);
  await expect(page.getByRole('heading', { name: 'Pas assez de signalements' })).toBeVisible();
  await page.getByRole('link', { name: 'Signaler un problème' }).click();
  await expect(page.locator('#plate')).toHaveValue(plate);
  await expect(page.locator('app-liked-badge')).toHaveCount(0);
});
