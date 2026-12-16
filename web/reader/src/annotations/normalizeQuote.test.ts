import { describe, expect, it } from 'vitest';
import { normalizeQuote } from './normalizeQuote';

describe('normalizeQuote (string)', () => {
  it('joins a line break with a single space', () => {
    expect(normalizeQuote('approaches are the most\nappropriate')).toBe(
      'approaches are the most appropriate',
    );
  });
  it('collapses runs of spaces, tabs and breaks, and trims', () => {
    expect(normalizeQuote('  you \t need\r\n\n to   do ')).toBe('you need to do');
  });
  it('leaves a hyphen at the end of a line as it is', () => {
    expect(normalizeQuote('an impor-\ntant point')).toMatch(/^an impor-\s?tant point$/);
  });
  it('never has double spaces', () => {
    expect(normalizeQuote('a \n b  \n  c')).not.toMatch(/ {2}/);
  });
});

describe('normalizeQuote (text-layer items)', () => {
  it('puts a space where a line ends', () => {
    expect(
      normalizeQuote([
        { str: 'approaches are the most', hasEOL: true },
        { str: 'appropriate', hasEOL: false },
      ]),
    ).toBe('approaches are the most appropriate');
  });
  it('puts a space between items that are not adjacent', () => {
    expect(
      normalizeQuote([
        { str: 'you', x: 10, width: 20 },
        { str: 'need', x: 40, width: 25 },
      ]),
    ).toBe('you need');
  });
  it('does not split a word made of adjacent items', () => {
    expect(
      normalizeQuote([
        { str: 'appro', x: 10, width: 30 },
        { str: 'priate', x: 40, width: 30 },
      ]),
    ).toBe('appropriate');
  });
  it('does not double a space already at the end of the line', () => {
    expect(normalizeQuote([{ str: 'the most ', hasEOL: true }, { str: 'appropriate' }])).toBe(
      'the most appropriate',
    );
  });
  it('skips empty items without extra spaces', () => {
    expect(normalizeQuote([{ str: 'and', hasEOL: true }, { str: '' }, { str: 'how' }])).toBe('and how');
  });
});
