import { describe, expect, it } from 'vitest';
import { formatAuthors } from './formatAuthors';

describe('formatAuthors', () => {
  it.each([
    ['Martin Kleppmann;Chris Riccomini;', 'Martin Kleppmann, Chris Riccomini'],
    ['A;B;', 'A, B'],
    ['A; B', 'A, B'],
    ['A;  B ; C;', 'A, B, C'],
    ['Bram Stoker', 'Bram Stoker'],
    ['', ''],
    [';', ''],
  ])('%j -> %j', (raw, shown) => {
    expect(formatAuthors(raw)).toBe(shown);
  });
});
