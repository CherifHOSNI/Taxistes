import { sinceFor, styleUrlFor } from './map-support';

describe('sinceFor', () => {
  const now = Date.UTC(2026, 9, 29, 15, 42);

  it('has no lower bound for "all"', () => {
    expect(sinceFor('all', now)).toBeUndefined();
  });

  it('rounds to the start of the UTC day', () => {
    expect(sinceFor('week', now)).toBe('2026-10-22T00:00:00.000Z');
    expect(sinceFor('month', now)).toBe('2026-09-29T00:00:00.000Z');
  });
});

describe('styleUrlFor', () => {
  it('picks the style of the UI language', () => {
    const template = 'https://taxistes.tn/tiles/styles/{lang}.json';
    expect(styleUrlFor(template, 'fr')).toBe('https://taxistes.tn/tiles/styles/fr.json');
    expect(styleUrlFor(template, 'ar-TN')).toBe('https://taxistes.tn/tiles/styles/ar.json');
    expect(styleUrlFor(template, 'en')).toBe('https://taxistes.tn/tiles/styles/en.json');
  });

  it('keeps a single style URL as it is', () => {
    expect(styleUrlFor('https://tiles.openfreemap.org/styles/liberty', 'ar-TN')).toBe(
      'https://tiles.openfreemap.org/styles/liberty',
    );
  });
});
