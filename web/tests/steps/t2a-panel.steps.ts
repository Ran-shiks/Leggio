import { expect } from '@playwright/test';
import type { DataTable } from 'playwright-bdd';
import {
  entry,
  normalise,
  openAtFraction,
  openBook,
  openPanel,
  reader,
  rememberQuote,
  lastQuote,
  storedAnnotations,
} from '../support/t2-annotations';
import {
  bookmarkLocator,
  pdfBookmarkLocator,
  rangeLocator,
  replaceSeededAnnotation,
  seedAnnotation,
  seededAnnotations,
} from '../support/t2-seed';
import { fixtureByTitle } from '../support/fixtures';
import { Given, Then } from '../support/world';
import { When } from '../support/t2-when';

const COLOUR_NAMES: Record<number, string> = { 1: 'Yellow', 2: 'Green', 3: 'Blue', 4: 'Pink', 5: 'Orange' };
const CHAPTERS: Record<string, string> = {
  'The castle is a veritable prison': 'Chapter 3',
  'I am the last of my race': 'Chapter 2',
  'Listen to them': 'Chapter 2',
};

// --- bookmarks (US-2.04) ---

When('I tap the bookmark button', async ({ world }) => {
  await world.page.getByTestId('bookmark-button').click();
});

Then('the bookmark button shows the page as bookmarked', async ({ world }) => {
  await expect(world.page.getByTestId('bookmark-button')).toHaveAttribute('aria-pressed', 'true');
});

Then('the bookmark button shows the page as not bookmarked', async ({ world }) => {
  await expect(world.page.getByTestId('bookmark-button')).toHaveAttribute('aria-pressed', 'false');
});

Then('the host has saved a bookmark at {int}%', async ({ world }, percent: number) => {
  await expect
    .poll(async () =>
      (await storedAnnotations(world)).some(
        (a) =>
          a.kind === 'bookmark' &&
          a.deletedAt === null &&
          a.locator.kind === 'position' &&
          Math.abs(a.locator.progression * 100 - percent) <= 3,
      ),
    )
    .toBe(true);
});

Given('the current page of {string} is bookmarked', async ({ world }, title: string) => {
  await openAtFraction(world, title, 30);
  const button = world.page.getByTestId('bookmark-button');
  await button.click();
  await expect(button).toHaveAttribute('aria-pressed', 'true');
});

Given('{string} has a bookmark at page {int}', async ({ world }, title: string, page: number) => {
  const book = fixtureByTitle(title);
  await seedAnnotation(world, {
    bookId: book.id,
    kind: 'bookmark',
    color: null,
    locator: pdfBookmarkLocator(page, book.pages ?? 240),
    quote: null,
    note: null,
  });
});

When('I open the bookmark at page {int} from the annotations panel', async ({ world }, page: number) => {
  await openPanel(world);
  await world.page
    .getByTestId('annotations-panel')
    .locator('[data-testid="annotation-entry"][data-kind="bookmark"]')
    .filter({ hasText: String(page) })
    .click();
});

// --- the panel (US-2.05) ---

Given('{string} has these annotations:', async ({ world }, title: string, table: DataTable) => {
  const book = fixtureByTitle(title);
  for (const row of table.hashes()) {
    const progression = parseInt(row.position, 10) / 100;
    if (row.type === 'bookmark') {
      await seedAnnotation(world, {
        bookId: book.id,
        kind: 'bookmark',
        color: null,
        locator: bookmarkLocator(progression),
        quote: null,
        note: null,
      });
    } else {
      await seedAnnotation(world, {
        bookId: book.id,
        kind: 'highlight',
        color: Number(row.colour),
        locator: rangeLocator(row.quote),
        quote: row.quote,
        note: row.note || null,
      });
    }
  }
  world.book = null;
});

When('I open the annotations panel', async ({ world }) => {
  if (!world.book) await openBook(world, 'Dracula');
  await openPanel(world);
});

When('I filter by {string}', async ({ world }, filter: string) => {
  const ids: Record<string, string> = {
    'colour 2': 'filter-colour-2',
    'with notes': 'filter-notes',
    bookmarks: 'filter-bookmarks',
  };
  await world.page.getByTestId(ids[filter]).click();
});

Then(
  'the panel lists, in this order: {string}, {string}, {string}, {string}',
  async ({ world }, a: string, b: string, c: string, d: string) => {
    await expect(world.page.getByTestId('annotations-panel').getByTestId('entry-title')).toHaveText([
      a,
      b,
      c,
      d,
    ]);
  },
);

Then(
  'the entry {string} shows the colour name, its chapter and the note {string}',
  async ({ world }, quote: string, note: string) => {
    const row = entry(world, quote);
    const colour = seededAnnotations(world).find((s) => s.quote === quote)!.color!;
    await expect(row.getByTestId('entry-colour')).toHaveText(COLOUR_NAMES[colour]);
    await expect(row.getByTestId('entry-chapter')).toHaveText(CHAPTERS[quote]);
    await expect(row.getByTestId('entry-note')).toHaveText(note);
  },
);

Then('the panel shows {int} entries', async ({ world }, count: number) => {
  await expect(world.page.getByTestId('annotations-panel').getByTestId('annotation-entry')).toHaveCount(
    count,
  );
});

When('I tap the entry {string} in the annotations panel', async ({ world }, quote: string) => {
  await openPanel(world);
  rememberQuote(world, quote);
  await entry(world, quote).click();
});

Given(
  'the highlight {string} points to a place where that text is not present',
  async ({ world }, quote: string) => {
    rememberQuote(world, quote);
    const seeded = seededAnnotations(world).find((a) => a.quote === quote)!;
    // Chapter 6 (spine item /6/12) never contains the quote; the reader looks for it only in the chapter of the CFI.
    await replaceSeededAnnotation(world, seeded.id, {
      locator: rangeLocator(quote, { cfiStart: '/6/12!/4/6' }),
    });
  },
);

Then('the entry {string} is marked {string}', async ({ world }, quote: string, mark: string) => {
  await expect(entry(world, quote).getByTestId('entry-warning')).toHaveText(mark);
});

Then('tapping it shows the quote without jumping', async ({ world }) => {
  const quote = lastQuote(world);
  const progressBefore = await world.progressText();
  const textBefore = await reader(world, (r) => r.visibleText());
  await entry(world, quote).click();
  await expect(world.page.getByTestId('quote-view')).toContainText(quote);
  expect(await world.progressText()).toBe(progressBefore);
  expect(normalise(await reader(world, (r) => r.visibleText()))).toBe(normalise(textBefore));
});
