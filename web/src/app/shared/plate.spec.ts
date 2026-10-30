import { formatPlate } from './plate';

describe('formatPlate', () => {
  it('spaces a normalised plate, in the script of the language', () => {
    expect(formatPlate('123TU4567', 'fr')).toBe('123 TU 4567');
    expect(formatPlate('123TU4567', 'ar-TN')).toBe('123 تونس 4567');
  });

  it('leaves other formats and missing plates alone', () => {
    expect(formatPlate('RS1234', 'fr')).toBe('RS1234');
    expect(formatPlate(undefined, 'fr')).toBe('');
  });
});
