import { sinceFor } from './map-support';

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
