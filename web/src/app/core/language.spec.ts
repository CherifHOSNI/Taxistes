import { preferredLanguage } from './language';

describe('preferredLanguage', () => {
  it('keeps a stored choice', () => {
    expect(preferredLanguage('ar-TN', ['en-US'])).toBe('ar-TN');
  });

  it('ignores an unknown stored value', () => {
    expect(preferredLanguage('de', ['en-GB'])).toBe('en');
  });

  it('serves any Arabic browser the Tunisian strings', () => {
    expect(preferredLanguage(null, ['ar-EG', 'fr'])).toBe('ar-TN');
  });

  it('defaults to French', () => {
    expect(preferredLanguage(null, ['de-DE', 'it'])).toBe('fr');
    expect(preferredLanguage(null, [])).toBe('fr');
  });
});
