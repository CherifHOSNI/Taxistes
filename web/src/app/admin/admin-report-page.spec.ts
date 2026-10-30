import { segments } from './admin-report-page';

describe('segments', () => {
  it('keeps the whole text when there is no hint', () => {
    expect(segments('rien à signaler')).toEqual([{ text: 'rien à signaler', hint: false }]);
  });

  it('cuts around each hint, in order', () => {
    const text = 'Le chauffeur Mohamed et Ali';
    expect(segments(text, [{ start: 24, end: 27 }, { start: 13, end: 20 }])).toEqual([
      { text: 'Le chauffeur ', hint: false },
      { text: 'Mohamed', hint: true },
      { text: ' et ', hint: false },
      { text: 'Ali', hint: true },
    ]);
  });

  it('uses UTF-16 offsets like the server', () => {
    expect(segments('😀 Ali', [{ start: 3, end: 6 }])).toEqual([
      { text: '😀 ', hint: false },
      { text: 'Ali', hint: true },
    ]);
  });

  it('ignores overlapping or out-of-range hints', () => {
    expect(segments('abc', [{ start: 0, end: 2 }, { start: 1, end: 3 }, { start: 2, end: 9 }])).toEqual([
      { text: 'ab', hint: true },
      { text: 'c', hint: false },
    ]);
  });
});
