import { expect, openIn, test, uniquePlate } from './support';

test('a report card names its taxi and opens its page', async ({ page, request }) => {
  const plate = uniquePlate();
  const res = await request.post('/api/v1/reports', {
    headers: { 'X-Client-Platform': 'android', 'X-Install-Id': `e2e-${Math.random()}` },
    data: { incidentType: 'LUGGAGE_REFUSED', plate },
  });
  expect(res.status()).toBe(201);
  const id = (await res.json()).id as string;

  // a dev backend shows every taxi (threshold off); with the launch threshold the card names no taxi yet
  const card = await (await request.get(`/api/v1/reports/${id}`)).json();
  test.skip(!card.taxi, 'taxi below the visibility threshold on this backend');

  await openIn(page, 'fr', `/reports/${id}`);
  await expect(page.getByRole('heading', { name: 'Bagages refusés ou facturés' })).toBeVisible();
  await expect(page.getByTestId('card-plate')).toHaveText(plate);
  await page.getByTestId('card-open-taxi').click();
  await expect(page).toHaveURL(new RegExp(`/taxi\\?plate=${plate.replace(/ /g, '')}$`));
});
