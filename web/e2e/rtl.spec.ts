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
