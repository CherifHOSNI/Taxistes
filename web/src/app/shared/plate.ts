/** `123TU4567` → `123 TU 4567` (or `123 تونس 4567` in Arabic); anything else is returned as is. */
export function formatPlate(plate: string | null | undefined, lang: string): string {
  if (!plate) return '';
  const match = /^(\d+)TU(\d+)$/.exec(plate);
  if (!match) return plate;
  return `${match[1]} ${lang === 'ar-TN' ? 'تونس' : 'TU'} ${match[2]}`;
}
