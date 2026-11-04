import { megabytes } from './evidence-viewer';

describe('megabytes', () => {
  it('rounds to one decimal', () => {
    expect(megabytes(5 * 1024 * 1024)).toBe(5);
    expect(megabytes(1_300_000)).toBe(1.2);
    expect(megabytes(undefined)).toBe(0);
  });
});
